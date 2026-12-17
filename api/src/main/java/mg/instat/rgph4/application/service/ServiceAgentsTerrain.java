package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.AgentTerrain;
import mg.instat.rgph4.domain.entity.District;
import mg.instat.rgph4.domain.entity.Equipe;
import mg.instat.rgph4.domain.entity.Permission;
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

    private final UtilisateurCourant courant;
    private final AgentTerrainRepository agents;
    private final UtilisateurRepository utilisateurs;
    private final EquipeRepository equipes;
    private final RegionRepository regions;
    private final DistrictRepository districts;
    private final ServiceJournal journal;
    private final ServicePerimetre perimetre;
    private final ServiceEquipe serviceEquipe;
    private final IlotRepository ilots;
    private final ServiceEvaluationsQcm evaluations;
    private final EvaluationQcmRepository epreuves;

    /**
     * Personnes du vivier visibles : tout le pays pour l'admin et le national ; pour un coordonnateur, celles de son territoire
     * (zone de recrutement) et les membres des équipes de son territoire.
     */
    @Transactional(readOnly = true)
    public List<Vues.AgentTerrainVue> lister(Boolean disponibles) {
        List<AgentTerrain> liste = agents.findAllByOrderByNomAscPrenomAsc();
        if (!courant.utilisateur().estNational()) liste = liste.stream().filter(this::gere).toList();
        if (disponibles != null) liste = liste.stream().filter(a -> a.estDisponible() == disponibles).toList();
        return vues(liste);
    }

    @Transactional
    public Vues.AgentTerrainVue creer(Requetes.AgentTerrain r) {
        String[] zone = zoneAutorisee(zone(r.regionCode(), r.districtCode()));
        String mat = matriculeLibre(r.matricule(), null);
        AgentTerrain a = agents.save(AgentTerrain.builder().nom(r.nom().trim()).prenom(vide(r.prenom())).telephone(telephone(r.telephone()))
                .email(vide(r.email())).matricule(mat).regionCode(zone[0]).districtCode(zone[1]).build());
        journal.tracer("AGENT_TERRAIN_CREE", "AGENT_TERRAIN", a.getId(), Map.of("nom", a.nomComplet()));
        if (mat != null) evaluations.rattacherAutomatiquement();
        return vues(List.of(a)).get(0);
    }

    /** Coordonnées d'une personne ; reportées sur son compte de tablette quand elle est membre d'une équipe. */
    @Transactional
    public Vues.AgentTerrainVue modifier(Long id, Requetes.AgentTerrain r) {
        AgentTerrain a = agentGere(id);
        String[] zone = zoneAutorisee(zone(r.regionCode(), r.districtCode()));
        muterSiAutreDistrict(a, zone);
        String mat = matriculeLibre(r.matricule(), a.getId());
        boolean matriculeChange = !Objects.equals(mat, a.getMatricule());
        a.setNom(r.nom().trim()); a.setPrenom(vide(r.prenom())); a.setTelephone(telephone(r.telephone())); a.setEmail(vide(r.email()));
        a.setMatricule(mat);
        a.setRegionCode(zone[0]); a.setDistrictCode(zone[1]);
        if (a.getUtilisateurId() != null) utilisateurs.findById(a.getUtilisateurId()).ifPresent(u -> {
            u.setNom(a.getNom()); u.setPrenom(a.getPrenom()); u.setTelephone(a.getTelephone()); u.setEmail(a.getEmail());
            // l'équipe porte le nom de son chef
            if (u.getRole() == mg.instat.rgph4.domain.entity.Role.CHEF_EQUIPE && u.getEquipeId() != null) {
                equipes.findById(u.getEquipeId()).ifPresent(e -> e.setNom(a.nomComplet()));
            }
        });
        journal.tracer("AGENT_TERRAIN_MODIFIE", "AGENT_TERRAIN", id, Map.of("nom", a.nomComplet()));
        if (matriculeChange) { agents.flush(); evaluations.rattacherAutomatiquement(); }
        return vues(List.of(a)).get(0);
    }

    /** Retire une personne du vivier ; un membre d'équipe doit d'abord être retiré de son équipe. */
    @Transactional
    public void supprimer(Long id) {
        AgentTerrain a = agentGere(id);
        if (!a.estDisponible()) throw ErreurMetier.conflit(a.nomComplet() + " est membre d'une équipe : retirez-le d'abord de l'équipe");
        agents.delete(a);
        journal.tracer("AGENT_TERRAIN_SUPPRIME", "AGENT_TERRAIN", id, Map.of("nom", a.nomComplet()));
    }

    /**
     * Import CSV du vivier. Colonnes : nom;prenom;telephone;email;zone (zone = code de région ou de district, facultatif),
     * puis, facultatives, equipe;fonction (demande d'Oumar du 14/12/2026) : les lignes qui portent le même repère d'équipe
     * (A, B, 1, 2…) forment une équipe dont le chef est la ligne de fonction CHEF ; l'équipe est créée comme dans
     * « Créer une équipe » (code suivant de la phase par défaut, comptes tablette), si l'utilisateur a le droit de créer des équipes.
     * Rejouable : une personne déjà présente (même matricule, ou même nom, prénom et téléphone) voit ses coordonnées mises à jour,
     * et une équipe dont tous les membres sont déjà ensemble n'est pas recréée.
     * Dernière colonne facultative matricule (16/12/2026) : il retrouve la note de l'évaluation QCM saisie sur la tablette.
     */
    @Transactional
    public Vues.ResultatImportAgents importer(InputStream csv) throws IOException {
        List<String[]> lignes = ServiceReferentiel.lireCsv(csv, 1, false);
        List<AgentTerrain> tous = new ArrayList<>(agents.findAll());
        List<Vues.AgentImporte> res = new ArrayList<>();
        Map<String, List<LigneEquipe>> groupes = new LinkedHashMap<>();
        Set<String> groupesEnErreur = new HashSet<>();
        int crees = 0, existants = 0, erreurs = 0, n = 1;
        for (String[] l : lignes) {
            n++;
            String nom = l[0].trim(), prenom = col(l, 1), email = col(l, 3), zoneTexte = col(l, 4);
            String tel = col(l, 2);
            String repere = col(l, 5), fonction = col(l, 6), matriculeTexte = col(l, 7);
            try {
                boolean chef = estChef(fonction);
                tel = telephone(tel);
                final String telephone = tel;
                if (nom.isEmpty()) throw ErreurMetier.invalide("nom manquant");
                if (email != null && !email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) throw ErreurMetier.invalide("email « " + email + " » invalide");
                String[] zone = zoneTexte == null ? zoneAutorisee(new String[]{null, null}) : zoneAutorisee(zoneDe(zoneTexte));
                final String mat = matricule(matriculeTexte);
                Optional<AgentTerrain> deja = mat == null ? Optional.empty() : tous.stream().filter(a -> mat.equals(a.getMatricule())).findFirst();
                if (deja.isEmpty()) deja = tous.stream().filter(a -> a.getNom().equalsIgnoreCase(nom) && Objects.equals(min(a.getPrenom()), min(prenom))
                        && (telephone == null || a.getTelephone() == null || telephone.equals(a.getTelephone()))
                        && (mat == null || a.getMatricule() == null)).findFirst();
                if (mat != null) {
                    Long soi = deja.map(AgentTerrain::getId).orElse(null);
                    tous.stream().filter(a -> mat.equals(a.getMatricule()) && !Objects.equals(a.getId(), soi)).findFirst().ifPresent(a -> {
                        throw ErreurMetier.invalide("matricule " + mat + " déjà porté par " + a.nomComplet()); });
                }
                if (deja.isPresent()) {
                    AgentTerrain a = deja.get();
                    if (!gere(a)) throw ErreurMetier.invalide("déjà dans le vivier d'un autre territoire");
                    if (zoneTexte != null) muterSiAutreDistrict(a, zone);
                    if (tel != null) a.setTelephone(tel);
                    if (email != null) a.setEmail(email);
                    if (mat != null) a.setMatricule(mat);
                    if (zoneTexte != null) { a.setRegionCode(zone[0]); a.setDistrictCode(zone[1]); }
                    existants++;
                    res.add(new Vues.AgentImporte(n, "EXISTANT", nom, prenom, tel, zoneTexte, "déjà dans le vivier, coordonnées mises à jour"));
                    if (repere != null) groupes.computeIfAbsent(repere, k -> new ArrayList<>()).add(new LigneEquipe(n, a, chef));
                    continue;
                }
                AgentTerrain a = agents.save(AgentTerrain.builder().nom(nom).prenom(prenom).telephone(tel).email(email).matricule(mat)
                        .regionCode(zone[0]).districtCode(zone[1]).build());
                tous.add(a);
                crees++;
                res.add(new Vues.AgentImporte(n, "CREE", nom, prenom, tel, zoneTexte, null));
                if (repere != null) groupes.computeIfAbsent(repere, k -> new ArrayList<>()).add(new LigneEquipe(n, a, chef));
            } catch (ErreurMetier ex) {
                erreurs++;
                res.add(new Vues.AgentImporte(n, "ERREUR", nom, prenom, tel, zoneTexte, ex.getMessage()));
                if (repere != null) { groupes.computeIfAbsent(repere, k -> new ArrayList<>()); groupesEnErreur.add(repere); }
            }
        }
        List<Vues.EquipeImportee> equipesImportees = composerEquipes(groupes, groupesEnErreur);
        agents.flush();
        evaluations.rattacherAutomatiquement();
        journal.tracer("IMPORT_AGENTS_TERRAIN", "AGENT_TERRAIN", null, Map.of("crees", crees, "existants", existants, "erreurs", erreurs,
                "equipesCreees", equipesImportees.stream().filter(x -> x.statut().equals("CREEE")).count()));
        return new Vues.ResultatImportAgents(crees, existants, erreurs, res, equipesImportees);
    }

    private record LigneEquipe(int ligne, AgentTerrain agent, boolean chef) {}

    /**
     * Équipes demandées par la colonne equipe. Tout est vérifié AVANT d'appeler la création (une erreur levée dans
     * ServiceEquipe.creer annulerait l'import entier) : un seul chef, personnes disponibles et dans le territoire.
     */
    private List<Vues.EquipeImportee> composerEquipes(Map<String, List<LigneEquipe>> groupes, Set<String> groupesEnErreur) {
        if (groupes.isEmpty()) return List.of();
        UtilisateurSession u = courant.utilisateur();
        boolean peutCreer = u.a(Permission.EQUIPES_COMPOSER) || u.a(Permission.EQUIPES_GERER);
        List<Vues.EquipeImportee> res = new ArrayList<>();
        for (Map.Entry<String, List<LigneEquipe>> g : groupes.entrySet()) {
            String repere = g.getKey();
            List<LigneEquipe> ls = g.getValue();
            if (!peutCreer) { res.add(erreur(repere, "vous n'avez pas le droit de créer des équipes : les personnes sont seulement ajoutées au vivier")); continue; }
            if (groupesEnErreur.contains(repere)) { res.add(erreur(repere, "une ligne de cette équipe est en erreur : corrigez-la puis réimportez le fichier")); continue; }
            List<LigneEquipe> chefs = ls.stream().filter(LigneEquipe::chef).toList();
            if (chefs.size() != 1) { res.add(erreur(repere, chefs.isEmpty() ? "aucune ligne de fonction CHEF" : chefs.size() + " lignes de fonction CHEF (une seule attendue)")); continue; }
            List<AgentTerrain> agentsDuGroupe = ls.stream().filter(x -> !x.chef()).map(LigneEquipe::agent).toList();
            if (agentsDuGroupe.size() > 99) { res.add(erreur(repere, "une équipe compte 99 agents au plus")); continue; }
            // import rejoué : toutes les personnes sont déjà ensemble dans une même équipe
            Set<Long> equipesDesMembres = ls.stream().map(x -> equipeDe(x.agent())).collect(Collectors.toSet());
            if (equipesDesMembres.size() == 1 && !equipesDesMembres.contains(null)) {
                Long id = equipesDesMembres.iterator().next();
                res.add(new Vues.EquipeImportee(repere, "EXISTANTE", "déjà créée : équipe " + equipes.findById(id).map(Equipe::getCode).orElse("?"), null));
                continue;
            }
            Optional<LigneEquipe> prise = ls.stream().filter(x -> !x.agent().estDisponible()).findFirst();
            if (prise.isPresent()) { res.add(erreur(repere, "ligne " + prise.get().ligne() + " : " + prise.get().agent().nomComplet() + " est déjà membre d'une autre équipe")); continue; }
            Optional<LigneEquipe> horsZone = ls.stream().filter(x -> !perimetre.zoneGeree(x.agent().getRegionCode(), x.agent().getDistrictCode())).findFirst();
            if (horsZone.isPresent()) { res.add(erreur(repere, "ligne " + horsZone.get().ligne() + " : " + horsZone.get().agent().nomComplet() + " est hors de votre territoire (colonne zone)")); continue; }
            AgentTerrain chef = chefs.get(0).agent();
            if (chef.getRegionCode() == null && chef.getDistrictCode() == null && !u.estNational()) { res.add(erreur(repere, "le chef n'a pas de zone")); continue; }
            Vues.EquipeComposee c = serviceEquipe.creer(new Requetes.CreerEquipe(null, chef.getId(), agentsDuGroupe.stream().map(AgentTerrain::getId).toList(), null, null));
            res.add(new Vues.EquipeImportee(repere, "CREEE", "équipe " + c.equipe().code() + " créée avec " + c.comptes().size() + " compte(s) tablette", c));
        }
        return res;
    }

    private static Vues.EquipeImportee erreur(String repere, String message) { return new Vues.EquipeImportee(repere, "ERREUR", message, null); }

    private Long equipeDe(AgentTerrain a) {
        return a.getUtilisateurId() == null ? null : utilisateurs.findById(a.getUtilisateurId()).map(Utilisateur::getEquipeId).orElse(null);
    }

    /** Fonction de la ligne : CHEF (ou « chef d'équipe », C) ; tout le reste, vide compris, = agent cartographe. */
    static boolean estChef(String fonction) {
        if (fonction == null) return false;
        String f = fonction.trim().toUpperCase(Locale.ROOT);
        if (f.startsWith("CHEF") || f.equals("C")) return true;
        if (f.isEmpty() || f.startsWith("AGENT") || f.equals("A") || f.startsWith("CARTO")) return false;
        throw ErreurMetier.invalide("fonction « " + fonction + " » inconnue : CHEF ou AGENT");
    }

    // ---------- territoire du coordonnateur ----------

    /** Personne du vivier dans le territoire de l'utilisateur : par sa zone, ou parce qu'elle est membre d'une équipe de ce territoire. */
    private boolean gere(AgentTerrain a) {
        if (perimetre.zoneGeree(a.getRegionCode(), a.getDistrictCode())) return true;
        if (a.getUtilisateurId() == null) return false;
        return utilisateurs.findById(a.getUtilisateurId()).map(Utilisateur::getEquipeId).flatMap(equipes::findById)
                .map(e -> perimetre.zoneGeree(e.getRegionCode(), e.getDistrictCode())).orElse(false);
    }

    private AgentTerrain agentGere(Long id) {
        AgentTerrain a = agents.findById(id).orElseThrow(() -> ErreurMetier.introuvable("Agent introuvable"));
        if (!gere(a)) throw ErreurMetier.interdit(a.nomComplet() + " n'est pas dans votre territoire");
        return a;
    }

    /**
     * Zone d'une personne saisie par l'utilisateur : sans zone, un coordonnateur y met son territoire ; hors de son territoire, refus.
     * Seul l'administrateur (et le national) envoie une personne dans un autre district que le sien.
     */
    private String[] zoneAutorisee(String[] zone) {
        if (zone[0] == null && zone[1] == null && !courant.utilisateur().estNational()) zone = perimetre.zoneParDefaut();
        if (!perimetre.zoneGeree(zone[0], zone[1]))
            throw ErreurMetier.interdit("Zone hors de votre territoire : seul l'administrateur peut envoyer un agent dans un autre district");
        return zone;
    }

    /**
     * Envoi d'un membre d'équipe dans un autre district : il quitte son équipe (compte tablette supprimé) et redevient disponible
     * dans le vivier de son nouveau district. Refusé pour un chef d'équipe et pour un agent qui a encore des îlots.
     */
    private void muterSiAutreDistrict(AgentTerrain a, String[] zone) {
        if (a.getUtilisateurId() == null || Objects.equals(a.getDistrictCode(), zone[1]) && Objects.equals(a.getRegionCode(), zone[0])) return;
        Utilisateur u = utilisateurs.findById(a.getUtilisateurId()).orElse(null);
        if (u == null || u.getEquipeId() == null) return;
        Equipe e = equipes.findById(u.getEquipeId()).orElse(null);
        if (e == null) return;
        boolean memeZone = e.getDistrictCode() != null ? e.getDistrictCode().equals(zone[1])
                : e.getRegionCode() == null || e.getRegionCode().equals(zone[0]);
        if (memeZone) return;
        if (u.getRole() == mg.instat.rgph4.domain.entity.Role.CHEF_EQUIPE)
            throw ErreurMetier.conflit(a.nomComplet() + " est chef de l'équipe " + e.getCode() + " : supprimez ou recomposez l'équipe avant de l'envoyer dans un autre district");
        int nbIlots = ilots.findByAgentId(u.getId()).size();
        if (nbIlots > 0) throw ErreurMetier.conflit(a.nomComplet() + " a encore " + nbIlots + " îlot(s) dans l'équipe " + e.getCode()
                + " : le chef doit d'abord les confier à un autre agent");
        serviceEquipe.retirerMembre(e.getId(), u.getId());
        journal.tracer("AGENT_TERRAIN_MUTE", "AGENT_TERRAIN", a.getId(), Map.of("nom", a.nomComplet(), "equipeQuittee", e.getCode(),
                "district", String.valueOf(zone[1])));
    }

    List<Vues.AgentTerrainVue> vues(List<AgentTerrain> liste) {
        Set<Long> ids = liste.stream().map(AgentTerrain::getUtilisateurId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Utilisateur> comptes = utilisateurs.findAllById(ids).stream().collect(Collectors.toMap(Utilisateur::getId, Function.identity()));
        Map<Long, String> codes = equipes.findAll().stream().collect(Collectors.toMap(Equipe::getId, Equipe::getCode));
        // note QCM (17/12/2026, demande d'Oumar : classer les agents par note à la composition des équipes) = dernière épreuve terminée
        Map<Long, List<mg.instat.rgph4.domain.entity.EvaluationQcm>> parAgent = liste.isEmpty() ? Map.of()
                : epreuves.findByAgentIdInAndSupprimeeFalse(liste.stream().map(AgentTerrain::getId).toList()).stream()
                        .filter(mg.instat.rgph4.domain.entity.EvaluationQcm::terminee).collect(Collectors.groupingBy(mg.instat.rgph4.domain.entity.EvaluationQcm::getAgentId));
        return liste.stream().map(a -> {
            Utilisateur u = a.getUtilisateurId() == null ? null : comptes.get(a.getUtilisateurId());
            return new Vues.AgentTerrainVue(a.getId(), a.getNom(), a.getPrenom(), a.getTelephone(), a.getEmail(), a.getRegionCode(), a.getDistrictCode(),
                    a.estDisponible(), a.getUtilisateurId(), u == null ? null : u.getLogin(), u == null ? null : u.getRole(),
                    u == null ? null : u.getEquipeId(), u == null || u.getEquipeId() == null ? null : codes.get(u.getEquipeId()), a.getMatricule(),
                    note(parAgent.get(a.getId()), mg.instat.rgph4.domain.entity.EvaluationQcm::getNote), note(parAgent.get(a.getId()), mg.instat.rgph4.domain.entity.EvaluationQcm::getNbQuestions),
                    note(parAgent.get(a.getId()), mg.instat.rgph4.domain.entity.EvaluationQcm::pourcentage), parAgent.getOrDefault(a.getId(), List.of()).size());
        }).toList();
    }

    /** Valeur prise sur la dernière épreuve terminée (la plus récente reçue). */
    private static Integer note(List<mg.instat.rgph4.domain.entity.EvaluationQcm> l, Function<mg.instat.rgph4.domain.entity.EvaluationQcm, Integer> f) {
        if (l == null || l.isEmpty()) return null;
        return l.stream().max(Comparator.comparing(mg.instat.rgph4.domain.entity.EvaluationQcm::getRecueLe).thenComparing(mg.instat.rgph4.domain.entity.EvaluationQcm::getId)).map(f).orElse(null);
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

    private static String matricule(String saisi) {
        try { return mg.instat.rgph4.domain.service.Matricule.normaliser(saisi); }
        catch (IllegalArgumentException e) { throw ErreurMetier.invalide(e.getMessage()); }
    }

    /** Matricule saisi dans le formulaire, refusé s'il est déjà porté par une autre personne du vivier. */
    private String matriculeLibre(String saisi, Long soi) {
        String m = matricule(saisi);
        if (m != null) agents.findByMatriculeIgnoreCase(m).filter(a -> !a.getId().equals(soi)).ifPresent(a -> {
            throw ErreurMetier.conflit("Le matricule " + m + " est déjà porté par " + a.nomComplet()); });
        return m;
    }

    private static String col(String[] l, int i) { return l.length > i ? vide(l[i]) : null; }
    private static String vide(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static String min(String s) { return s == null ? null : s.trim().toLowerCase(Locale.ROOT); }
}
