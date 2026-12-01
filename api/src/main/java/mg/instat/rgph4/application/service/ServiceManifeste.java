package mg.instat.rgph4.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import mg.instat.rgph4.infrastructure.csweb.ClientCsweb;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Manifeste d'équipe, déposé dans CSWeb (RGPH4/equipes/{EQUIPE}/manifest.json) et lu par l'application CSPro du chef
 * avec syncfile : pré-ZD de l'équipe, lots d'îlots par agent, paquets de cartes en vigueur (version, taille, MD5).
 * L'application ne télécharge que les paquets dont la version a changé, puis les relaie aux agents en Bluetooth.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ServiceManifeste {

    private final EquipeRepository equipes;
    private final AffectationCommuneRepository affectations;
    private final CommuneRepository communes;
    private final PreZdRepository preZds;
    private final IlotRepository ilots;
    private final UtilisateurRepository utilisateurs;
    private final PaquetCarteRepository paquets;
    private final ClientCsweb csweb;
    private final ObjectMapper json;

    @Transactional(readOnly = true)
    public Map<String, Object> construire(Long equipeId) {
        Equipe e = equipes.findById(equipeId).orElseThrow(() -> ErreurMetier.introuvable("Équipe introuvable"));
        String racine = csweb.racine();
        List<String> codesCommunes = affectations.findByEquipeId(equipeId).stream().map(AffectationCommune::getCommuneCode).sorted().toList();
        Map<String, String> nomsCommunes = communes.findAllById(codesCommunes).stream().collect(Collectors.toMap(Commune::getCode, Commune::getNom));
        List<PaquetCarte> publies = codesCommunes.isEmpty() ? List.of() : paquets.findByStatutAndCommuneCodeIn(StatutPaquet.PUBLIE, codesCommunes);
        Map<Long, Utilisateur> membres = utilisateurs.findByEquipeIdOrderByNom(equipeId).stream()
                .collect(Collectors.toMap(Utilisateur::getId, u -> u, (a, b) -> a, LinkedHashMap::new));

        List<Map<String, Object>> lc = new ArrayList<>();
        for (String c : codesCommunes) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", c);
            m.put("nom", nomsCommunes.get(c));
            m.put("vecteur", publies.stream().filter(p -> p.getType() == TypePaquet.VECTEUR_COMMUNE && c.equals(p.getCommuneCode()))
                    .findFirst().map(p -> paquet(p, racine)).orElse(null));
            lc.add(m);
        }
        List<Map<String, Object>> lp = new ArrayList<>();
        for (PreZd p : preZds.findByEquipeIdOrderByCode(equipeId)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", p.getCode());
            m.put("commune", p.getCommuneCode());
            m.put("statut", p.getStatut().name());
            m.put("raster", publies.stream().filter(x -> x.getType() == TypePaquet.RASTER_PREZD && p.getCode().equals(x.getPreZdCode()))
                    .findFirst().map(x -> paquet(x, racine)).orElse(null));
            m.put("limite", publies.stream().filter(x -> x.getType() == TypePaquet.LIMITE_PREZD && p.getCode().equals(x.getPreZdCode()))
                    .findFirst().map(x -> paquet(x, racine)).orElse(null));
            m.put("ilots", ilots.findByPreZdCodeOrderByNumero(p.getCode()).stream().map(i -> {
                Map<String, Object> mi = new LinkedHashMap<>();
                mi.put("numero", i.getNumero());
                Utilisateur a = i.getAgentId() == null ? null : membres.get(i.getAgentId());
                mi.put("agent", a == null ? null : a.getLogin());
                mi.put("statut", i.getStatut().name());
                mi.put("limite", publies.stream().filter(x -> x.getType() == TypePaquet.LIMITE_ILOT && p.getCode().equals(x.getPreZdCode()) && i.getNumero().equals(x.getIlotNumero()))
                        .findFirst().map(x -> paquet(x, racine)).orElse(null));
                return mi;
            }).toList());
            lp.add(m);
        }
        Map<String, Object> man = new LinkedHashMap<>();
        man.put("format", 1);
        man.put("equipe", e.getCode());
        man.put("genere_le", Instant.now().toString());
        man.put("chef", membres.values().stream().filter(u -> u.getRole() == Role.CHEF_EQUIPE && u.isActif()).map(Utilisateur::getLogin).findFirst().orElse(null));
        man.put("agents", membres.values().stream().filter(u -> u.getRole() == Role.AGENT && u.isActif())
                .map(u -> Map.of("login", u.getLogin(), "nom", u.nomComplet())).toList());
        man.put("communes", lc);
        man.put("pre_zd", lp);
        return man;
    }

    /** Régénère et dépose les manifestes. Une panne de CSWeb n'annule pas l'affectation : elle est journalisée. */
    public void publierPourEquipes(Collection<Long> equipeIds) {
        if (!csweb.actif()) return;
        for (Long id : new TreeSet<>(equipeIds)) {
            if (id == null) continue;
            try {
                Map<String, Object> man = construire(id);
                Path tmp = Files.createTempFile("manifest", ".json");
                try {
                    json.copy().enable(SerializationFeature.INDENT_OUTPUT).writeValue(tmp.toFile(), man);
                    csweb.deposerFichier(csweb.racine() + "/equipes/" + man.get("equipe") + "/manifest.json", tmp);
                } finally {
                    Files.deleteIfExists(tmp);
                }
            } catch (IOException | RuntimeException ex) {
                log.error("Manifeste de l'équipe {} non déposé : {}", id, ex.getMessage());
            }
        }
    }

    public Set<Long> equipesDeLaCommune(String commune) {
        return affectations.findByCommuneCode(commune).stream().map(AffectationCommune::getEquipeId).collect(Collectors.toSet());
    }

    private static Map<String, Object> paquet(PaquetCarte p, String racine) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("fichier", p.getNomFichier());
        m.put("version", p.getVersion());
        m.put("taille", p.getTailleOctets());
        m.put("md5", p.getMd5());
        m.put("chemin", ServicePaquet.cheminCsweb(p, racine));
        return m;
    }
}
