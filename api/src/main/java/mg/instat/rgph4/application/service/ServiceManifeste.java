package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.port.PasserelleCsweb;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Manifeste d'équipe, déposé dans CSWeb (RGPH4/equipes/{ZXXX}/manifest.json, ZXXX = univers de synchronisation = phase +
 * numéro d'équipe, règle du 04/12/2026) et lu par l'application CSPro du chef
 * avec syncfile : pré-ZD de l'équipe, lots d'îlots par agent, paquets de cartes en vigueur (version, taille, MD5).
 * L'application ne télécharge que les paquets dont la version a changé, puis les relaie aux agents en Bluetooth.
 */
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
    private final PasserelleCsweb csweb;
    private final LocaliteRepository localites;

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
            m.put("ilots_limite", publies.stream().filter(x -> x.getType() == TypePaquet.LIMITE_ILOTS_PREZD && p.getCode().equals(x.getPreZdCode()))
                    .findFirst().map(x -> paquet(x, racine)).orElse(null)); // un seul fichier pour tous les îlots (06/12/2026)
            m.put("zds", publies.stream().filter(x -> x.getType() == TypePaquet.LIMITE_ZD && p.getCode().equals(x.getPreZdCode()))
                    .sorted(Comparator.comparing(PaquetCarte::getIlotNumero)).map(x -> { Map<String, Object> mz = new LinkedHashMap<>(); mz.put("numero", x.getIlotNumero()); mz.put("limite", paquet(x, racine)); return mz; }).toList());
            m.put("localites", localites.findByPreZdCodeOrderByOrdreAscNomAsc(p.getCode()).stream().map(l -> {
                Map<String, Object> ml = new LinkedHashMap<>();
                ml.put("nom", l.getNom()); ml.put("type", l.getType().name()); ml.put("menages_estimes", l.getMenagesEstimes());
                ml.put("longitude", l.getLongitude()); ml.put("latitude", l.getLatitude());
                return ml;
            }).toList());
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
        man.put("univers", e.univers());
        man.put("phase", e.getPhase());
        man.put("equipe", e.getCode());
        man.put("genere_le", Instant.now().toString());
        man.put("chef", membres.values().stream().filter(u -> u.getRole() == Role.CHEF_EQUIPE && u.isActif()).map(Utilisateur::getLogin).findFirst().orElse(null));
        man.put("agents", membres.values().stream().filter(u -> u.getRole() == Role.AGENT && u.isActif())
                .map(u -> Map.of("login", u.getLogin(), "nom", u.nomComplet())).toList());
        man.put("communes", lc);
        man.put("pre_zd", lp);
        return man;
    }

    /** Le dépôt des manifestes passe par la file d'attente de {@link ServiceDepotCsweb} (après validation de la transaction, puis relances). */

    public Set<Long> equipesDeLaCommune(String commune) {
        return affectations.findByCommuneCode(commune).stream().map(AffectationCommune::getEquipeId).collect(Collectors.toSet());
    }

    private static Map<String, Object> paquet(PaquetCarte p, String racine) {
        Map<String, Object> m = new LinkedHashMap<>();
        String chemin = ServicePaquet.cheminCsweb(p, racine);
        m.put("fichier", chemin.substring(chemin.lastIndexOf('/') + 1)); // nom fixe dans CSWeb (sans version) : c'est lui que le mobile télécharge
        m.put("version", p.getVersion());
        m.put("taille", p.getTailleOctets());
        m.put("md5", p.getMd5());
        m.put("chemin", chemin);
        return m;
    }
}
