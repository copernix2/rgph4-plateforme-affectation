package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import mg.instat.rgph4.domain.service.IdentifiantsTablette;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Équipes composées à partir du vivier des agents de terrain : on choisit le chef puis les agents. La plateforme attribue
 * le code (numéro suivant dans la phase, 001…), donne à l'équipe le nom de son chef, et crée pour chaque membre son compte
 * de tablette : login ZXXXYY (00 = chef) et code à 4 chiffres, enregistrés dans CSWeb ; le code reste lisible par les superviseurs dans la liste des membres.
 */
@Service
@RequiredArgsConstructor
public class ServiceEquipe {

    /** Profils qui relisent les codes à 4 chiffres des tablettes (pas les chefs ni les agents eux-mêmes). */

    private final UtilisateurCourant courant;
    private final EquipeRepository equipes;
    private final RegionRepository regions;
    private final DistrictRepository districts;
    private final UtilisateurRepository utilisateurs;
    private final AgentTerrainRepository agentsTerrain;
    private final AffectationCommuneRepository affectations;
    private final PreZdRepository preZds;
    private final IlotRepository ilots;
    private final JetonRafraichissementRepository jetons;
    private final PasswordEncoder encodeur;
    private final ServiceUtilisateur serviceUtilisateur;
    private final ServiceDepotCsweb depot;
    private final ServiceCasCsweb serviceCas;
    private final ServicePerimetre perimetre;
    private final ServiceJournal journal;
    private final ServiceParametres parametres;

    @Transactional(readOnly = true)
    public List<Vues.EquipeVue> lister() {
        return perimetre.equipesVisibles().stream().map(this::vue).toList();
    }

    @Transactional(readOnly = true)
    public Vues.EquipeVue lire(Long id) { return vue(perimetre.equipeVisible(id)); }

    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Vues.EquipeComposee creer(Requetes.CreerEquipe r) {
        int phase = r.phase() != null ? r.phase() : parametres.phaseParDefaut().chiffre;
        Phase.de(phase);
        List<Long> agentIds = r.agentIds() == null ? List.of() : r.agentIds().stream().distinct().toList();
        if (agentIds.contains(r.chefId())) throw ErreurMetier.invalide("Le chef d'équipe ne peut pas être aussi agent de l'équipe");
        AgentTerrain chef = disponible(r.chefId());
        List<AgentTerrain> membres = agentIds.stream().map(this::disponible).toList();
        if (membres.size() > 99) throw ErreurMetier.invalide("Une équipe compte 99 agents au plus");

        String[] zone = r.regionCode() != null || r.districtCode() != null ? zone(r.regionCode(), r.districtCode())
                : chef.getRegionCode() != null || chef.getDistrictCode() != null ? new String[]{chef.getRegionCode(), chef.getDistrictCode()}
                : perimetre.zoneParDefaut();
        // un coordonnateur compose les équipes de son territoire, avec des personnes recrutées dans ce territoire (demande du 14/12/2026)
        if (!perimetre.zoneGeree(zone[0], zone[1]))
            throw ErreurMetier.interdit("La zone de l'équipe est hors de votre territoire : choisissez votre région ou un de vos districts");
        for (AgentTerrain a : concat(chef, membres)) {
            if (!perimetre.zoneGeree(a.getRegionCode(), a.getDistrictCode()))
                throw ErreurMetier.interdit(a.nomComplet() + " est recruté hors de votre territoire : seul l'administrateur peut l'envoyer dans ce district");
        }
        String code;
        try {
            code = IdentifiantsTablette.codeEquipeSuivant(equipes.findByPhaseOrderByCode(phase).stream().map(Equipe::getCode).toList());
        } catch (IllegalArgumentException e) { throw ErreurMetier.invalide(e.getMessage()); }
        Equipe e = equipes.save(Equipe.builder().code(code).phase(phase).nom(chef.nomComplet())
                .regionCode(zone[0]).districtCode(zone[1]).build());

        List<Vues.CompteGenere> comptes = new ArrayList<>();
        comptes.add(creerCompte(e, chef, Role.CHEF_EQUIPE, IdentifiantsTablette.CHEF));
        int yy = 0;
        for (AgentTerrain a : membres) comptes.add(creerCompte(e, a, Role.AGENT, String.format("%02d", ++yy)));
        journal.tracer("EQUIPE_CREEE", "EQUIPE", e.getId(), Map.of("code", code, "phase", phase, "chef", chef.nomComplet(), "agents", membres.size()));
        republier(e); // EQUIPE_TERRAIN dans CSWeb dès la création
        return new Vues.EquipeComposee(vue(e), comptes);
    }

    /** Ajoute des agents du vivier à une équipe existante : numéros YY à la suite des logins déjà attribués. */
    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Vues.EquipeComposee ajouterMembres(Long id, Requetes.AjouterMembres r) {
        Equipe e = perimetre.equipeGeree(id);
        List<AgentTerrain> nouveaux = r.agentIds().stream().distinct().map(this::disponible).toList();
        for (AgentTerrain a : nouveaux) {
            if (!perimetre.zoneGeree(a.getRegionCode(), a.getDistrictCode()))
                throw ErreurMetier.interdit(a.nomComplet() + " est recruté hors de votre territoire : seul l'administrateur peut l'envoyer dans ce district");
        }
        List<Vues.CompteGenere> comptes = new ArrayList<>();
        for (AgentTerrain a : nouveaux) {
            String yy;
            try {
                yy = IdentifiantsTablette.numeroAgentSuivant(utilisateurs.findByEquipeIdOrderByNom(id).stream().map(Utilisateur::getLogin).toList(), e.getPhase(), e.getCode());
            } catch (IllegalArgumentException ex) { throw ErreurMetier.invalide(ex.getMessage()); }
            comptes.add(creerCompte(e, a, Role.AGENT, yy));
        }
        journal.tracer("EQUIPE_MEMBRES_AJOUTES", "EQUIPE", id, Map.of("code", e.getCode(), "agents", nouveaux.size()));
        republier(e);
        return new Vues.EquipeComposee(vue(e), comptes);
    }

    @Transactional(readOnly = true)
    public List<Vues.MembreVue> membres(Long id) {
        perimetre.equipeVisible(id);
        boolean voitMotsDePasse = courant.utilisateur().a(mg.instat.rgph4.domain.entity.Permission.COMPTES_MOT_DE_PASSE);
        List<Utilisateur> us = utilisateurs.findByEquipeIdOrderByNom(id);
        // un agent ne voit que lui-même
        if (courant.utilisateur().role() == Role.AGENT) us = us.stream().filter(x -> x.getId().equals(courant.utilisateur().id())).toList();
        Map<Long, AgentTerrain> parCompte = agentsTerrain.findByUtilisateurIdIn(us.stream().map(Utilisateur::getId).toList()).stream()
                .collect(Collectors.toMap(AgentTerrain::getUtilisateurId, Function.identity()));
        return us.stream().sorted(Comparator.comparing((Utilisateur u) -> u.getRole() != Role.CHEF_EQUIPE).thenComparing(Utilisateur::getLogin))
                .map(u -> new Vues.MembreVue(u.getId(), Optional.ofNullable(parCompte.get(u.getId())).map(AgentTerrain::getId).orElse(null),
                        u.getLogin(), u.getRole(), u.getNom(), u.getPrenom(), u.getTelephone(), u.getEmail(), u.isActif(), u.getCswebSynchroLe(),
                        u.getCswebErreur(), u.getDerniereConnexion(), u.getCreeLe(), ilots.findByAgentId(u.getId()).size(),
                        voitMotsDePasse ? u.getMotDePasseTablette() : null))
                .toList();
    }

    /**
     * Retire un agent de l'équipe : son compte de tablette est supprimé (plateforme et CSWeb) et la personne retourne au vivier.
     * Refusé pour le chef (supprimez ou recomposez l'équipe) et pour un agent qui a encore des îlots.
     */
    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public void retirerMembre(Long id, Long utilisateurId) {
        Equipe e = perimetre.equipeGeree(id);
        Utilisateur u = utilisateurs.findById(utilisateurId).filter(x -> id.equals(x.getEquipeId()))
                .orElseThrow(() -> ErreurMetier.introuvable("Ce membre n'appartient pas à l'équipe " + e.getCode()));
        if (u.getRole() == Role.CHEF_EQUIPE) throw ErreurMetier.conflit("Le chef ne peut pas être retiré seul : supprimez l'équipe pour la recomposer");
        int nbIlots = ilots.findByAgentId(u.getId()).size();
        if (nbIlots > 0) throw ErreurMetier.conflit(u.nomComplet() + " a encore " + nbIlots + " îlot(s) : le chef d'équipe doit d'abord les confier à un autre agent");
        supprimerCompte(u);
        journal.tracer("EQUIPE_MEMBRE_RETIRE", "EQUIPE", id, Map.of("code", e.getCode(), "login", u.getLogin()));
        republier(e);
    }

    /**
     * Supprime une équipe : les comptes de tablette de ses membres sont supprimés et les personnes retournent au vivier.
     * Refusé tant que l'équipe a des communes ou des pré-ZD affectées, ou que ses agents ont des îlots.
     */
    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public void supprimer(Long id) {
        Equipe e = equipe(id);
        int nbCommunes = affectations.findByEquipeId(id).size(), nbPreZd = preZds.findByEquipeIdOrderByCode(id).size();
        if (nbCommunes > 0 || nbPreZd > 0) {
            throw ErreurMetier.conflit("L'équipe " + e.getCode() + " a encore " + nbCommunes + " commune(s) et " + nbPreZd
                    + " pré-ZD affectées : retirez-les d'abord dans « Communes → équipes »");
        }
        List<Utilisateur> membres = utilisateurs.findByEquipeIdOrderByNom(id);
        for (Utilisateur u : membres) {
            if (!ilots.findByAgentId(u.getId()).isEmpty()) throw ErreurMetier.conflit(u.nomComplet() + " a encore des îlots affectés");
        }
        membres.forEach(this::supprimerCompte);
        utilisateurs.flush();
        serviceCas.retirerTout(id); // membres « remplacés » dans EQUIPE_TERRAIN ; rien d'autre n'est actif (ni commune ni pré-ZD)
        equipes.delete(e);
        journal.tracer("EQUIPE_SUPPRIMEE", "EQUIPE", id, Map.of("code", e.getCode(), "phase", e.getPhase(), "membres", membres.size()));
    }

    /**
     * Zone, état et phase de l'équipe ; le code et le nom (celui du chef) ne se modifient pas.
     * Changer la phase renomme les identifiants de tablette des membres (0XXXYY ↔ 1XXXYY) et leur attribue un nouveau code à 4 chiffres.
     */
    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Vues.EquipeVue modifier(Long id, Requetes.ModifierEquipe r) {
        Equipe e = equipe(id);
        String[] zone = zone(r.regionCode(), r.districtCode());
        e.setRegionCode(zone[0]); e.setDistrictCode(zone[1]);
        if (r.actif() != null) e.setActif(r.actif());
        utilisateurs.findByEquipeIdOrderByNom(id).forEach(u -> { u.setRegionCode(e.getRegionCode()); u.setDistrictCode(e.getDistrictCode()); });
        if (r.phase() != null && r.phase() != e.getPhase()) changerPhase(e, r.phase());
        journal.tracer("EQUIPE_MODIFIEE", "EQUIPE", id, Map.of("code", e.getCode(), "actif", e.isActif(), "phase", e.getPhase()));
        return vue(e);
    }

    /** Passage formation ↔ terrain : nouveaux identifiants ZXXXYY (même équipe, même YY) et nouveaux codes, anciens comptes CSWeb supprimés. */
    private void changerPhase(Equipe e, int phase) {
        List<Utilisateur> membres = utilisateurs.findByEquipeIdOrderByNom(e.getId());
        for (Utilisateur u : membres) {
            int nb = ilots.findByAgentId(u.getId()).size();
            if (nb > 0) throw ErreurMetier.conflit(u.nomComplet() + " a déjà " + nb + " îlot(s) : la phase d'une équipe ne change plus une fois le travail commencé");
        }
        if (equipes.findByPhaseAndCode(phase, e.getCode()).isPresent())
            throw ErreurMetier.conflit("Une équipe " + e.getCode() + " existe déjà en phase " + phase + " : impossible d'y passer celle-ci");
        Map<Utilisateur, String> nouveaux = new LinkedHashMap<>();
        for (Utilisateur u : membres) {
            String yy = IdentifiantsTablette.numeroAgent(u.getLogin());
            if (yy == null) throw ErreurMetier.conflit("Identifiant non conforme à la convention ZXXXYY : " + u.getLogin());
            String login = IdentifiantsTablette.login(phase, e.getCode(), yy);
            if (utilisateurs.existsByLoginIgnoreCase(login)) throw ErreurMetier.conflit("L'identifiant " + login + " est déjà attribué : impossible de passer l'équipe en phase " + phase);
            nouveaux.put(u, login);
        }
        int ancienne = e.getPhase();
        e.setPhase(phase);
        nouveaux.forEach((u, login) -> {
            String ancien = u.getLogin();
            serviceUtilisateur.supprimerCompteCsweb(u);
            String mdp = IdentifiantsTablette.motDePasse();
            u.setLogin(login); u.setPhase(phase);
            u.setMotDePasse(encodeur.encode(mdp)); u.setMotDePasseTablette(mdp);
            jetons.revoquerTous(u.getId());
            serviceUtilisateur.synchroniserCsweb(u, mdp);
            journal.tracer("UTILISATEUR_RENOMME", "UTILISATEUR", u.getId(), Map.of("ancien", ancien, "nouveau", login, "motif", "phase " + ancienne + " → " + phase));
        });
        republier(e);
    }

    // ---------- règles internes ----------

    private Vues.CompteGenere creerCompte(Equipe e, AgentTerrain a, Role role, String yy) {
        String login = IdentifiantsTablette.login(e.getPhase(), e.getCode(), yy);
        if (utilisateurs.existsByLoginIgnoreCase(login)) throw ErreurMetier.conflit("Le login " + login + " est déjà attribué");
        String mdp = IdentifiantsTablette.motDePasse();
        Utilisateur u = utilisateurs.save(Utilisateur.builder().login(login).nom(a.getNom()).prenom(a.getPrenom()).telephone(a.getTelephone())
                .email(a.getEmail()).role(role).phase(e.getPhase()).equipeId(e.getId()).regionCode(e.getRegionCode())
                .districtCode(e.getDistrictCode()).motDePasse(encodeur.encode(mdp)).motDePasseTablette(mdp).build());
        a.setUtilisateurId(u.getId());
        serviceUtilisateur.synchroniserCsweb(u, mdp);
        journal.tracer("UTILISATEUR_CREE", "UTILISATEUR", u.getId(), Map.of("login", login, "role", role.name(), "phase", e.getPhase(), "origine", "equipe"));
        return new Vues.CompteGenere(u.getId(), login, mdp, role, u.getNom(), u.getPrenom(), u.getTelephone(), u.getCswebErreur());
    }

    /** Supprime le compte de tablette d'un membre ; la personne reste (ou entre) dans le vivier, disponible. */
    void supprimerCompte(Utilisateur u) {
        AgentTerrain a = agentsTerrain.findByUtilisateurId(u.getId()).orElseGet(() -> AgentTerrain.builder().nom(u.getNom()).prenom(u.getPrenom())
                .telephone(u.getTelephone()).email(u.getEmail()).regionCode(u.getRegionCode()).districtCode(u.getDistrictCode()).build());
        a.setUtilisateurId(null);
        agentsTerrain.save(a);
        serviceUtilisateur.supprimerCompteCsweb(u);
        jetons.revoquerTous(u.getId());
        utilisateurs.delete(u);
    }

    private AgentTerrain disponible(Long agentTerrainId) {
        AgentTerrain a = agentsTerrain.findById(agentTerrainId).orElseThrow(() -> ErreurMetier.introuvable("Agent introuvable dans le vivier : " + agentTerrainId));
        if (!a.estDisponible()) throw ErreurMetier.conflit(a.nomComplet() + " est déjà membre d'une équipe");
        return a;
    }

    private static List<AgentTerrain> concat(AgentTerrain chef, List<AgentTerrain> agents) {
        List<AgentTerrain> l = new ArrayList<>(agents); l.add(0, chef); return l;
    }

    private Equipe equipe(Long id) { return equipes.findById(id).orElseThrow(() -> ErreurMetier.introuvable("Équipe introuvable")); }

    /** La liste des membres (EQUIPE_TERRAIN) et le manifeste suivent chaque changement de composition de l'équipe. */
    private void republier(Equipe e) { depot.demanderManifestes(List.of(e.getId())); }

    /** Zone : le district l'emporte et donne sa région. */
    private String[] zone(String regionCode, String districtCode) {
        String r = regionCode == null || regionCode.isBlank() ? null : regionCode, d = districtCode == null || districtCode.isBlank() ? null : districtCode;
        if (d != null) return new String[]{districts.findById(d).map(District::getRegionCode).orElseThrow(() -> ErreurMetier.invalide("District inconnu : " + d)), d};
        if (r != null && !regions.existsById(r)) throw ErreurMetier.invalide("Région inconnue : " + r);
        return new String[]{r, null};
    }

    private Vues.EquipeVue vue(Equipe e) {
        List<Utilisateur> membres = utilisateurs.findByEquipeIdOrderByNom(e.getId());
        String chef = membres.stream().filter(u -> u.getRole() == Role.CHEF_EQUIPE && u.isActif())
                .map(Utilisateur::nomComplet).findFirst().orElse(null);
        int agents = (int) membres.stream().filter(u -> u.getRole() == Role.AGENT && u.isActif()).count();
        List<String> communes = affectations.findByEquipeId(e.getId()).stream().map(AffectationCommune::getCommuneCode).sorted().toList();
        return new Vues.EquipeVue(e.getId(), e.getCode(), e.getPhase(), e.univers(), e.getNom(), e.getRegionCode(), e.getDistrictCode(), e.isActif(), chef, agents,
                communes, preZds.findByEquipeIdOrderByCode(e.getId()).size());
    }
}
