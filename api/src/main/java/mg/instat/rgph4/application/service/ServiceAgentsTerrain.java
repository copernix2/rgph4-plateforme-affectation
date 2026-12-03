package mg.instat.rgph4.application.service;

import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.AgentTerrain;
import mg.instat.rgph4.domain.entity.District;
import mg.instat.rgph4.domain.entity.Equipe;
import mg.instat.rgph4.domain.entity.Utilisateur;
import mg.instat.rgph4.domain.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Vivier des agents de terrain : les personnes sont importées (CSV) ou saisies depuis la partie Équipes, avant toute équipe.
 * La composition des équipes ({@link ServiceEquipe}) puise ensuite dans les personnes disponibles.
 */
@Service
@RequiredArgsConstructor
public class ServiceAgentsTerrain {

    private final AgentTerrainRepository agents;
    private final UtilisateurRepository utilisateurs;
    private final EquipeRepository equipes;
    private final RegionRepository regions;
    private final DistrictRepository districts;
    private final ServiceJournal journal;

    @Transactional(readOnly = true)
    public List<Vues.AgentTerrainVue> lister(Boolean disponibles) {
        List<AgentTerrain> liste = agents.findAllByOrderByNomAscPrenomAsc();
        if (disponibles != null) liste = liste.stream().filter(a -> a.estDisponible() == disponibles).toList();
        return vues(liste);
    }

    @Transactional
    public Vues.AgentTerrainVue creer(Requetes.AgentTerrain r) {
        String[] zone = zone(r.regionCode(), r.districtCode());
        AgentTerrain a = agents.save(AgentTerrain.builder().nom(r.nom().trim()).prenom(vide(r.prenom())).telephone(telephone(r.telephone()))
                .email(vide(r.email())).regionCode(zone[0]).districtCode(zone[1]).build());
        journal.tracer("AGENT_TERRAIN_CREE", "AGENT_TERRAIN", a.getId(), Map.of("nom", a.nomComplet()));
        return vues(List.of(a)).get(0);
    }

    /** Coordonnées d'une personne ; reportées sur son compte de tablette quand elle est membre d'une équipe. */
    @Transactional
    public Vues.AgentTerrainVue modifier(Long id, Requetes.AgentTerrain r) {
        AgentTerrain a = agents.findById(id).orElseThrow(() -> ErreurMetier.introuvable("Agent introuvable"));
        String[] zone = zone(r.regionCode(), r.districtCode());
        a.setNom(r.nom().trim()); a.setPrenom(vide(r.prenom())); a.setTelephone(telephone(r.telephone())); a.setEmail(vide(r.email()));
        a.setRegionCode(zone[0]); a.setDistrictCode(zone[1]);
        if (a.getUtilisateurId() != null) utilisateurs.findById(a.getUtilisateurId()).ifPresent(u -> {
            u.setNom(a.getNom()); u.setPrenom(a.getPrenom()); u.setTelephone(a.getTelephone()); u.setEmail(a.getEmail());
            // l'équipe porte le nom de son chef
            if (u.getRole() == mg.instat.rgph4.domain.entity.Role.CHEF_EQUIPE && u.getEquipeId() != null) {
                equipes.findById(u.getEquipeId()).ifPresent(e -> e.setNom(a.nomComplet()));
            }
        });
        journal.tracer("AGENT_TERRAIN_MODIFIE", "AGENT_TERRAIN", id, Map.of("nom", a.nomComplet()));
        return vues(List.of(a)).get(0);
    }

    /** Retire une personne du vivier ; un membre d'équipe doit d'abord être retiré de son équipe. */
    @Transactional
    public void supprimer(Long id) {
        AgentTerrain a = agents.findById(id).orElseThrow(() -> ErreurMetier.introuvable("Agent introuvable"));
        if (!a.estDisponible()) throw ErreurMetier.conflit(a.nomComplet() + " est membre d'une équipe : retirez-le d'abord de l'équipe");
        agents.delete(a);
        journal.tracer("AGENT_TERRAIN_SUPPRIME", "AGENT_TERRAIN", id, Map.of("nom", a.nomComplet()));
    }

    /**
     * Import CSV du vivier. Colonnes : nom;prenom;telephone;email;zone (zone = code de région ou de district, facultatif).
     * Rejouable : une personne déjà présente (même nom, prénom et téléphone) voit ses coordonnées mises à jour.
     */
    @Transactional
    public Vues.ResultatImportAgents importer(InputStream csv) throws IOException {
        List<String[]> lignes = ServiceReferentiel.lireCsv(csv, 1, false);
        List<AgentTerrain> tous = new ArrayList<>(agents.findAll());
        List<Vues.AgentImporte> res = new ArrayList<>();
        int crees = 0, existants = 0, erreurs = 0, n = 1;
        for (String[] l : lignes) {
            n++;
            String nom = l[0].trim(), prenom = col(l, 1), email = col(l, 3), zoneTexte = col(l, 4);
            String tel = col(l, 2);
            try {
                tel = telephone(tel);
                final String telephone = tel;
                if (nom.isEmpty()) throw ErreurMetier.invalide("nom manquant");
                if (email != null && !email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) throw ErreurMetier.invalide("email « " + email + " » invalide");
                String[] zone = zoneDe(zoneTexte);
                Optional<AgentTerrain> deja = tous.stream().filter(a -> a.getNom().equalsIgnoreCase(nom) && Objects.equals(min(a.getPrenom()), min(prenom))
                        && (telephone == null || a.getTelephone() == null || telephone.equals(a.getTelephone()))).findFirst();
                if (deja.isPresent()) {
                    AgentTerrain a = deja.get();
                    if (tel != null) a.setTelephone(tel);
                    if (email != null) a.setEmail(email);
                    if (zoneTexte != null) { a.setRegionCode(zone[0]); a.setDistrictCode(zone[1]); }
                    existants++;
                    res.add(new Vues.AgentImporte(n, "EXISTANT", nom, prenom, tel, zoneTexte, "déjà dans le vivier, coordonnées mises à jour"));
                    continue;
                }
                AgentTerrain a = agents.save(AgentTerrain.builder().nom(nom).prenom(prenom).telephone(tel).email(email)
                        .regionCode(zone[0]).districtCode(zone[1]).build());
                tous.add(a);
                crees++;
                res.add(new Vues.AgentImporte(n, "CREE", nom, prenom, tel, zoneTexte, null));
            } catch (ErreurMetier ex) {
                erreurs++;
                res.add(new Vues.AgentImporte(n, "ERREUR", nom, prenom, tel, zoneTexte, ex.getMessage()));
            }
        }
        journal.tracer("IMPORT_AGENTS_TERRAIN", "AGENT_TERRAIN", null, Map.of("crees", crees, "existants", existants, "erreurs", erreurs));
        return new Vues.ResultatImportAgents(crees, existants, erreurs, res);
    }

    List<Vues.AgentTerrainVue> vues(List<AgentTerrain> liste) {
        Set<Long> ids = liste.stream().map(AgentTerrain::getUtilisateurId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Utilisateur> comptes = utilisateurs.findAllById(ids).stream().collect(Collectors.toMap(Utilisateur::getId, Function.identity()));
        Map<Long, String> codes = equipes.findAll().stream().collect(Collectors.toMap(Equipe::getId, Equipe::getCode));
        return liste.stream().map(a -> {
            Utilisateur u = a.getUtilisateurId() == null ? null : comptes.get(a.getUtilisateurId());
            return new Vues.AgentTerrainVue(a.getId(), a.getNom(), a.getPrenom(), a.getTelephone(), a.getEmail(), a.getRegionCode(), a.getDistrictCode(),
                    a.estDisponible(), a.getUtilisateurId(), u == null ? null : u.getLogin(), u == null ? null : u.getRole(),
                    u == null ? null : u.getEquipeId(), u == null || u.getEquipeId() == null ? null : codes.get(u.getEquipeId()));
        }).toList();
    }

    /** Zone saisie dans le formulaire : le district l'emporte et donne sa région. */
    private String[] zone(String regionCode, String districtCode) {
        String r = vide(regionCode), d = vide(districtCode);
        if (d != null) {
            District di = districts.findById(d).orElseThrow(() -> ErreurMetier.invalide("District inconnu : " + d));
            return new String[]{di.getRegionCode(), d};
        }
        if (r != null && !regions.existsById(r)) throw ErreurMetier.invalide("Région inconnue : " + r);
        return new String[]{r, null};
    }

    /** Zone du CSV : un seul code, de district (région déduite) ou de région. */
    private String[] zoneDe(String code) {
        if (code == null) return new String[]{null, null};
        Optional<District> d = districts.findById(code);
        if (d.isPresent()) return new String[]{d.get().getRegionCode(), code};
        if (regions.existsById(code)) return new String[]{code, null};
        throw ErreurMetier.invalide("zone « " + code + " » inconnue : attendu un code de région ou de district");
    }

    private static String telephone(String saisi) {
        try { return mg.instat.rgph4.domain.service.TelephoneMalgache.normaliser(saisi); }
        catch (IllegalArgumentException e) { throw ErreurMetier.invalide(e.getMessage()); }
    }

    private static String col(String[] l, int i) { return l.length > i ? vide(l[i]) : null; }
    private static String vide(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static String min(String s) { return s == null ? null : s.trim().toLowerCase(Locale.ROOT); }
}
