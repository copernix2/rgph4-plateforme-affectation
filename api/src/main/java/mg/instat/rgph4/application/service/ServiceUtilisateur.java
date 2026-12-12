package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.Equipe;
import mg.instat.rgph4.domain.entity.Permission;
import mg.instat.rgph4.domain.entity.Role;
import mg.instat.rgph4.domain.entity.Utilisateur;
import mg.instat.rgph4.domain.repository.EquipeRepository;
import mg.instat.rgph4.domain.repository.JetonRafraichissementRepository;
import mg.instat.rgph4.domain.repository.RegionRepository;
import mg.instat.rgph4.domain.repository.UtilisateurRepository;
import mg.instat.rgph4.domain.service.IdentifiantsTablette;
import mg.instat.rgph4.application.port.PasserelleCsweb;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Comptes nominatifs. Les chefs d'équipe et les agents ont aussi un compte CSWeb (même login, même mot de passe)
 * pour se connecter à l'application CSPro des tablettes. Le mot de passe en clair n'est jamais conservé.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ServiceUtilisateur {

    private static final Set<Role> ROLES_TABLETTE = EnumSet.of(Role.CONTROLEUR, Role.CHEF_EQUIPE, Role.AGENT);
    /** Comptes créés et supprimés par la composition des équipes (partie Équipes), pas depuis la gestion des comptes. */
    private static final Set<Role> ROLES_EQUIPE = EnumSet.of(Role.CHEF_EQUIPE, Role.AGENT);

    private final UtilisateurCourant courant;
    private final UtilisateurRepository utilisateurs;
    private final EquipeRepository equipes;
    private final RegionRepository regions;
    private final mg.instat.rgph4.domain.repository.DistrictRepository districts;
    private final JetonRafraichissementRepository jetons;
    private final mg.instat.rgph4.domain.repository.AgentTerrainRepository agentsTerrain;
    private final PasswordEncoder encodeur;
    private final PasserelleCsweb csweb;
    private final ServiceJournal journal;
    private final ServicePerimetre perimetre;
    private final mg.instat.rgph4.domain.service.CompteurEchecsConnexion echecsConnexion;
    private final ServiceDroits droits;

    @Transactional(readOnly = true)
    public List<Vues.UtilisateurVue> lister(Long equipeId) {
        UtilisateurSession u = courant.utilisateur();
        List<Utilisateur> liste;
        if (equipeId != null) {
            perimetre.equipeVisible(equipeId);
            liste = utilisateurs.findByEquipeIdOrderByNom(equipeId);
        } else if (u.estNational()) {
            liste = utilisateurs.findAllByOrderByLogin();
        } else {
            Set<Long> visibles = perimetre.equipesVisibles().stream().map(Equipe::getId).collect(Collectors.toSet());
            liste = utilisateurs.findAllByOrderByLogin().stream()
                    .filter(x -> x.getEquipeId() != null && visibles.contains(x.getEquipeId())).toList();
        }
        Map<Long, String> codes = codesEquipes();
        return liste.stream().map(x -> vue(x, codes)).toList();
    }

    @Transactional
    public Vues.UtilisateurVue creer(Requetes.CreerUtilisateur r) {
        verifierDroitSurRole(r.role());
        if (ROLES_EQUIPE.contains(r.role())) throw ErreurMetier.invalide("Les chefs d'équipe et les agents se créent dans la partie Équipes : ajoutez la personne au vivier puis composez l'équipe");
        String login = r.login().toLowerCase();
        if (utilisateurs.existsByLoginIgnoreCase(login)) throw ErreurMetier.conflit("Le login " + login + " existe déjà");
        verifierRattachement(r.role(), r.equipeId(), r.regionCode(), r.districtCode(), null);
        verifierMotDePasse(r.role(), r.motDePasse());
        Utilisateur u = Utilisateur.builder().login(login).nom(r.nom()).prenom(r.prenom()).telephone(telephone(r.telephone()))
                .email(r.email()).role(r.role()).equipeId(r.equipeId()).regionCode(regionDe(r.role(), r.equipeId(), r.regionCode(), r.districtCode()))
                .districtCode(districtDe(r.role(), r.equipeId(), r.districtCode()))
                .phase(r.equipeId() == null ? null : equipes.findById(r.equipeId()).map(Equipe::getPhase).orElse(null))
                .motDePasse(encodeur.encode(r.motDePasse())).mdpAChanger(!ROLES_TABLETTE.contains(r.role()))
                .motDePasseTablette(ROLES_TABLETTE.contains(r.role()) ? r.motDePasse() : null).build();
        Set<Long> supp = droits.idsDesCodes(r.roles(), r.role());
        if (supp != null) u.setRolesSupplementaires(supp);
        utilisateurs.save(u);
        synchroniserCsweb(u, r.motDePasse());
        journal.tracer("UTILISATEUR_CREE", "UTILISATEUR", u.getId(), Map.of("login", login, "role", r.role().name(), "roles", droits.codesRoles(u)));
        if (!u.getRolesSupplementaires().isEmpty()) droits.tracerAttribution(u, Set.of(), u.getRolesSupplementaires());
        return vue(u);
    }

    /**
     * Import des comptes web depuis un fichier (login;nom;prenom;telephone;email;profil;zone;mot_de_passe), à la manière du
     * fichier des agents de Kairos : l'administrateur charge d'un coup tous les comptes des superviseurs, contrôleurs et
     * géomaticiens. Un login déjà connu est mis à jour (identité, profil, zone ; mot de passe seulement s'il est fourni) ; un
     * mot de passe vide est tiré au hasard et renvoyé une seule fois. Les chefs d'équipe et les agents passent par le vivier.
     */
    @Transactional
    public Vues.ResultatImportComptes importer(java.io.InputStream csv) throws java.io.IOException {
        verifierDroitSurRole(Role.ADMIN);
        List<String[]> lignes = ServiceReferentiel.lireCsv(csv, 2, true);
        List<Vues.CompteImporte> res = new ArrayList<>();
        int crees = 0, existants = 0, erreurs = 0, n = 1;
        for (String[] l : lignes) {
            n++;
            String login = l[0].trim().toLowerCase(), nom = col(l, 1), prenom = col(l, 2), tel = col(l, 3), email = col(l, 4),
                    profil = col(l, 5), zone = col(l, 6), mdp = col(l, 7);
            try {
                if (!login.matches("[a-z0-9._-]{3,64}")) throw ErreurMetier.invalide("login « " + login + " » invalide : minuscules, chiffres, point, tiret ; 3 à 64 caractères");
                if (nom == null) throw ErreurMetier.invalide("nom manquant");
                String[] profils = profil == null ? new String[]{null} : profil.split(",");
                Role role = roleDe(profils[0]);
                List<String> codesSupp = java.util.Arrays.stream(profils).skip(1).map(String::trim).filter(x -> !x.isEmpty()).toList();
                if (ROLES_EQUIPE.contains(role)) throw ErreurMetier.invalide("un chef d'équipe ou un agent se crée par le vivier puis la composition d'équipe");
                if (email != null && !email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) throw ErreurMetier.invalide("email « " + email + " » invalide");
                String telephone = telephone(tel);
                String[] z = zoneDe(role, zone);
                verifierRattachement(role, null, z[0], z[1], null);
                Optional<Utilisateur> deja = utilisateurs.findByLoginIgnoreCase(login);
                if (deja.isPresent()) {
                    Utilisateur u = deja.get();
                    if (ROLES_EQUIPE.contains(u.getRole())) throw ErreurMetier.invalide("ce login est celui d'un chef ou d'un agent : il se gère dans la partie Équipes");
                    u.setNom(nom); u.setPrenom(prenom); u.setTelephone(telephone); u.setEmail(email);
                    u.setRole(role); u.setRegionCode(z[0]); u.setDistrictCode(z[1]);
                    Set<Long> supp = droits.idsDesCodes(codesSupp, role);
                    if (!supp.equals(u.getRolesSupplementaires())) { droits.tracerAttribution(u, new HashSet<>(u.getRolesSupplementaires()), supp); u.setRolesSupplementaires(supp); }
                    if (mdp != null) { verifierMotDePasse(role, mdp); appliquerMotDePasse(u, mdp); u.setMdpAChanger(!ROLES_TABLETTE.contains(role)); }
                    else if (ROLES_TABLETTE.contains(role) && u.isActif()) synchroniserCsweb(u, null);
                    existants++;
                    res.add(new Vues.CompteImporte(n, "EXISTANT", login, nom, prenom, role.name(), zone, null, "compte déjà présent, mis à jour" + (mdp != null ? " avec le mot de passe du fichier" : "")));
                    continue;
                }
                boolean genere = mdp == null;
                String motDePasse = genere ? (ROLES_TABLETTE.contains(role) ? IdentifiantsTablette.motDePasse() : mg.instat.rgph4.domain.service.MotDePasseInitial.generer()) : mdp;
                verifierMotDePasse(role, motDePasse);
                Utilisateur u = Utilisateur.builder().login(login).nom(nom).prenom(prenom).telephone(telephone).email(email).role(role)
                        .regionCode(z[0]).districtCode(z[1]).motDePasse(encodeur.encode(motDePasse)).mdpAChanger(!ROLES_TABLETTE.contains(role))
                        .motDePasseTablette(ROLES_TABLETTE.contains(role) ? motDePasse : null).rolesSupplementaires(droits.idsDesCodes(codesSupp, role)).build();
                utilisateurs.save(u);
                synchroniserCsweb(u, motDePasse);
                if (!u.getRolesSupplementaires().isEmpty()) droits.tracerAttribution(u, Set.of(), u.getRolesSupplementaires());
                crees++;
                res.add(new Vues.CompteImporte(n, "CREE", login, nom, prenom, role.name(), zone, genere ? motDePasse : null,
                        u.getCswebErreur() != null ? "compte tablette CSWeb : " + u.getCswebErreur() : null));
            } catch (ErreurMetier ex) {
                erreurs++;
                res.add(new Vues.CompteImporte(n, "ERREUR", login, nom, prenom, profil, zone, null, ex.getMessage()));
            }
        }
        journal.tracer("IMPORT_COMPTES", "UTILISATEUR", null, Map.of("crees", crees, "existants", existants, "erreurs", erreurs));
        return new Vues.ResultatImportComptes(crees, existants, erreurs, res);
    }

    /** Profil du fichier : nom du rôle (SUPERVISEUR_REGIONAL, « superviseur régional », « district »…). */
    static Role roleDe(String profil) {
        if (profil == null) throw ErreurMetier.invalide("profil manquant");
        String p = java.text.Normalizer.normalize(profil.trim(), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toUpperCase(Locale.ROOT).replaceAll("[\\s'-]+", "_");
        switch (p) {
            case "ADMINISTRATEUR" -> { return Role.ADMIN; }
            case "NATIONAL" -> { return Role.SUPERVISEUR_NATIONAL; }
            case "REGIONAL" -> { return Role.SUPERVISEUR_REGIONAL; }
            case "DEPARTEMENTAL", "DISTRICT", "SUPERVISEUR_DISTRICT" -> { return Role.SUPERVISEUR_DEPARTEMENTAL; }
            default -> { }
        }
        try { return Role.valueOf(p); }
        catch (IllegalArgumentException e) { throw ErreurMetier.invalide("profil « " + profil + " » inconnu : " + java.util.Arrays.toString(Role.values())); }
    }

    /** Zone du fichier (code de région ou de district) → {région, district} selon le rôle. */
    private String[] zoneDe(Role role, String zone) {
        if (zone == null) return new String[]{null, null};
        Optional<mg.instat.rgph4.domain.entity.District> d = districts.findById(zone);
        if (d.isPresent()) return role == Role.SUPERVISEUR_REGIONAL ? new String[]{d.get().getRegionCode(), null} : new String[]{d.get().getRegionCode(), zone};
        if (regions.existsById(zone)) return new String[]{zone, null};
        throw ErreurMetier.invalide("zone « " + zone + " » inconnue : attendu un code de région ou de district");
    }

    private static String col(String[] l, int i) { return l.length > i && !l[i].isBlank() ? l[i].trim() : null; }

    @Transactional
    public Vues.UtilisateurVue modifier(Long id, Requetes.ModifierUtilisateur r) {
        Utilisateur u = utilisateurs.findById(id).orElseThrow(() -> ErreurMetier.introuvable("Compte introuvable"));
        verifierDroitSurRole(u.getRole());
        verifierDroitSurRole(r.role());
        if ((ROLES_EQUIPE.contains(u.getRole()) || ROLES_EQUIPE.contains(r.role()))
                && (u.getRole() != r.role() || !Objects.equals(u.getEquipeId(), r.equipeId()))) {
            throw ErreurMetier.invalide("Le rôle et l'équipe d'un chef ou d'un agent se gèrent dans la partie Équipes (composition de l'équipe)");
        }
        verifierRattachement(r.role(), r.equipeId(), r.regionCode(), r.districtCode(), u.getId());
        boolean etaitActif = u.isActif();
        u.setNom(r.nom()); u.setPrenom(r.prenom()); u.setTelephone(telephone(r.telephone())); u.setEmail(r.email());
        u.setRole(r.role()); u.setEquipeId(r.equipeId()); u.setRegionCode(regionDe(r.role(), r.equipeId(), r.regionCode(), r.districtCode()));
        u.setDistrictCode(districtDe(r.role(), r.equipeId(), r.districtCode()));
        if (r.actif() != null) u.setActif(r.actif());
        Set<Long> supp = droits.idsDesCodes(r.roles(), r.role());
        if (supp != null && !supp.equals(u.getRolesSupplementaires())) {
            droits.tracerAttribution(u, new HashSet<>(u.getRolesSupplementaires()), supp);
            u.setRolesSupplementaires(supp);
        }
        agentsTerrain.findByUtilisateurId(u.getId()).ifPresent(a -> {
            a.setNom(u.getNom()); a.setPrenom(u.getPrenom()); a.setTelephone(u.getTelephone()); a.setEmail(u.getEmail());
        });
        if (u.getId().equals(courant.utilisateur().id()) && !u.isActif()) throw ErreurMetier.invalide("Vous ne pouvez pas désactiver votre propre compte");
        if (!u.isActif()) jetons.revoquerTous(u.getId());

        if (ROLES_TABLETTE.contains(u.getRole()) && csweb.actif()) {
            if (etaitActif && !u.isActif()) supprimerCsweb(u);
            else if (u.isActif() && !etaitActif) u.setCswebErreur("Compte réactivé : réinitialisez le mot de passe pour recréer le compte tablette");
            else if (u.isActif()) synchroniserCsweb(u, null);
        }
        journal.tracer("UTILISATEUR_MODIFIE", "UTILISATEUR", u.getId(), Map.of("role", u.getRole().name(), "actif", u.isActif()));
        return vue(u);
    }

    @Transactional
    public Vues.UtilisateurVue reinitialiserMotDePasse(Long id, String motDePasse) {
        Utilisateur u = utilisateurs.findById(id).orElseThrow(() -> ErreurMetier.introuvable("Compte introuvable"));
        verifierDroitSur(u);
        verifierMotDePasse(u.getRole(), motDePasse);
        appliquerMotDePasse(u, motDePasse);
        u.setMdpAChanger(!ROLES_TABLETTE.contains(u.getRole()));
        jetons.revoquerTous(u.getId());
        journal.tracer("MOT_DE_PASSE_REINITIALISE", "UTILISATEUR", u.getId(), null);
        return vue(u);
    }

    /**
     * Recrée le compte de tablette dans CSWeb avec un nouveau code à 4 chiffres (compte jamais synchronisé, en erreur,
     * ou réactivé). Le code est renvoyé une seule fois ; la synchronisation doit réussir, sinon rien n'est changé.
     */
    @Transactional
    public Vues.CompteTablette recreerCompteTablette(Long id) {
        Utilisateur u = utilisateurs.findById(id).orElseThrow(() -> ErreurMetier.introuvable("Compte introuvable"));
        verifierDroitSur(u);
        if (!ROLES_TABLETTE.contains(u.getRole())) throw ErreurMetier.invalide("Ce profil n'a pas de compte de tablette");
        if (!u.isActif()) throw ErreurMetier.invalide("Compte désactivé : réactivez-le d'abord");
        if (!csweb.actif()) throw ErreurMetier.invalide("CSWeb n'est pas branché sur la plateforme");
        String mdp = IdentifiantsTablette.motDePasse();
        try {
            csweb.enregistrerCompte(u.getLogin(), u.getPrenom(), u.getNom(), u.getEmail(), u.getTelephone(), mdp);
        } catch (RuntimeException e) {
            u.setCswebErreur(tronquer(e.getMessage()));
            throw new ErreurMetier(HttpStatus.BAD_GATEWAY, "CSWeb a refusé le compte tablette : " + e.getMessage());
        }
        u.setMotDePasse(encodeur.encode(mdp));
        u.setMotDePasseTablette(mdp);
        u.setCswebSynchroLe(Instant.now());
        u.setCswebErreur(null);
        jetons.revoquerTous(u.getId());
        journal.tracer("COMPTE_TABLETTE_RECREE", "UTILISATEUR", u.getId(), Map.of("login", u.getLogin()));
        return new Vues.CompteTablette(vue(u), mdp);
    }

    /** Profil web : 8 caractères au moins. Compte de tablette : le code à 4 chiffres de la convention suffit. */
    static void verifierMotDePasse(Role role, String mdp) {
        int min = ROLES_TABLETTE.contains(role) ? IdentifiantsTablette.LONGUEUR_MOT_DE_PASSE : 8;
        if (mdp == null || mdp.length() < min) throw ErreurMetier.invalide("Mot de passe trop court : " + min + " caractères au moins");
    }

    /** Lève le blocage après trop d'échecs de connexion (G17) ; le blocage par adresse n'est pas concerné. */
    @Transactional
    public Vues.UtilisateurVue deverrouiller(Long id) {
        Utilisateur u = utilisateurs.findById(id).orElseThrow(() -> ErreurMetier.introuvable("Compte introuvable"));
        verifierDroitSur(u);
        boolean leve = echecsConnexion.debloquer(u.getLogin().toLowerCase());
        journal.tracer("COMPTE_DEVERROUILLE", "UTILISATEUR", u.getId(), Map.of("login", u.getLogin(), "etaitBloque", leve));
        return vue(u);
    }

    /** Change le mot de passe et le pousse vers CSWeb pour les comptes de tablette. */
    @Transactional
    public void appliquerMotDePasse(Utilisateur u, String motDePasse) {
        u.setMotDePasse(encodeur.encode(motDePasse));
        u.setMdpModifieLe(Instant.now());
        u.setMotDePasseTablette(ROLES_TABLETTE.contains(u.getRole()) ? motDePasse : null);
        if (u.isActif()) synchroniserCsweb(u, motDePasse);
    }

    void synchroniserCsweb(Utilisateur u, String motDePasse) {
        if (!ROLES_TABLETTE.contains(u.getRole()) || !csweb.actif()) return;
        try {
            csweb.enregistrerCompte(u.getLogin(), u.getPrenom(), u.getNom(), u.getEmail(), u.getTelephone(), motDePasse);
            u.setCswebSynchroLe(Instant.now());
            u.setCswebErreur(null);
        } catch (RuntimeException e) {
            log.warn("Synchronisation CSWeb du compte {} impossible : {}", u.getLogin(), e.getMessage());
            u.setCswebErreur(tronquer(e.getMessage()));
        }
    }

    /** Suppression définitive d'un compte de tablette (membre retiré d'une équipe) : un échec CSWeb est journalisé, pas bloquant. */
    void supprimerCompteCsweb(Utilisateur u) {
        if (!ROLES_TABLETTE.contains(u.getRole()) || !csweb.actif()) return;
        try {
            csweb.supprimerCompte(u.getLogin());
        } catch (RuntimeException e) {
            log.warn("Suppression du compte tablette {} dans CSWeb impossible : {}", u.getLogin(), e.getMessage());
            journal.tracer("CSWEB_SUPPRESSION_ECHEC", "UTILISATEUR", u.getId(), Map.of("login", u.getLogin(), "erreur", tronquer(e.getMessage())));
        }
    }

    private void supprimerCsweb(Utilisateur u) {
        try {
            csweb.supprimerCompte(u.getLogin());
            u.setCswebSynchroLe(Instant.now());
            u.setCswebErreur(null);
        } catch (RuntimeException e) {
            u.setCswebErreur(tronquer("Suppression du compte tablette impossible : " + e.getMessage()));
        }
    }

    /** Création et modification des comptes (coordonnateurs, contrôleurs, géomaticiens…) : l'administrateur seul (03/12/2026). */
    private void verifierDroitSurRole(Role cible) {
        if (courant.utilisateur().a(Permission.COMPTES_GERER)) return;
        throw ErreurMetier.interdit("Votre profil ne gère pas les comptes " + cible + " (permission comptes.gerer)");
    }

    /**
     * Mot de passe d'un compte existant : l'administrateur pour tous ; un coordonnateur (national, régional, de district) pour les
     * chefs et agents des équipes de son territoire.
     */
    private void verifierDroitSur(Utilisateur cible) {
        UtilisateurSession moi = courant.utilisateur();
        if (moi.a(Permission.COMPTES_GERER)) return;
        if (moi.a(Permission.COMPTES_MOT_DE_PASSE) && ROLES_EQUIPE.contains(cible.getRole()) && cible.getEquipeId() != null) {
            perimetre.equipeGeree(cible.getEquipeId());
            return;
        }
        throw ErreurMetier.interdit("Votre profil ne gère pas le compte " + cible.getLogin());
    }

    private void verifierRattachement(Role role, Long equipeId, String regionCode, String districtCode, Long idExistant) {
        if (role == Role.CHEF_EQUIPE || role == Role.AGENT) {
            if (equipeId == null) throw ErreurMetier.invalide("Un chef d'équipe ou un agent doit être rattaché à une équipe");
            equipes.findById(equipeId).orElseThrow(() -> ErreurMetier.introuvable("Équipe introuvable"));
            if (role == Role.CHEF_EQUIPE) {
                boolean autreChef = utilisateurs.findByEquipeIdAndRole(equipeId, Role.CHEF_EQUIPE).stream()
                        .anyMatch(c -> c.isActif() && !c.getId().equals(idExistant));
                if (autreChef) throw ErreurMetier.conflit("Cette équipe a déjà un chef d'équipe actif");
            }
        } else if (equipeId != null) {
            throw ErreurMetier.invalide("Seuls les chefs d'équipe et les agents sont rattachés à une équipe");
        }
        if (role == Role.SUPERVISEUR_REGIONAL) {
            if (regionCode == null || !regions.existsById(regionCode)) throw ErreurMetier.invalide("Un superviseur régional doit avoir une région valide");
        }
        if (role == Role.SUPERVISEUR_DEPARTEMENTAL || role == Role.CONTROLEUR) {
            if (districtCode == null || !districts.existsById(districtCode)) throw ErreurMetier.invalide("Un superviseur départemental ou un contrôleur doit avoir un district valide");
        }
    }

    private String regionDe(Role role, Long equipeId, String regionCode, String districtCode) {
        if (equipeId != null) return equipes.findById(equipeId).map(Equipe::getRegionCode).orElse(null);
        if (role == Role.SUPERVISEUR_REGIONAL) return regionCode;
        if (districtCode != null) return districts.findById(districtCode).map(mg.instat.rgph4.domain.entity.District::getRegionCode).orElse(null);
        return null;
    }

    private String districtDe(Role role, Long equipeId, String districtCode) {
        if (equipeId != null) return equipes.findById(equipeId).map(Equipe::getDistrictCode).orElse(null);
        return role == Role.SUPERVISEUR_DEPARTEMENTAL || role == Role.CONTROLEUR ? districtCode : null;
    }

    private Map<Long, String> codesEquipes() {
        return equipes.findAll().stream().collect(Collectors.toMap(Equipe::getId, Equipe::getCode));
    }

    /** Vue complète d'un compte (connexion, /me) : avec ses permissions effectives. */
    public Vues.UtilisateurVue vue(Utilisateur u) { return vue(u, codesEquipes(), true); }

    private Vues.UtilisateurVue vue(Utilisateur u, Map<Long, String> codes) { return vue(u, codes, false); }

    private Vues.UtilisateurVue vue(Utilisateur u, Map<Long, String> codes, boolean avecPermissions) {
        return new Vues.UtilisateurVue(u.getId(), u.getLogin(), u.getNom(), u.getPrenom(), u.getTelephone(), u.getEmail(),
                u.getRole(), u.getEquipeId(), u.getEquipeId() == null ? null : codes.get(u.getEquipeId()), u.getPhase(), u.getRegionCode(), u.getDistrictCode(),
                u.isActif(), u.getCswebSynchroLe(), u.getCswebErreur(), u.getDerniereConnexion(), voitCodesTablette() ? u.getMotDePasseTablette() : null,
                u.isMdpAChanger(), echecsConnexion.verrous().get(u.getLogin().toLowerCase()), droits.codesRoles(u),
                avecPermissions ? droits.permissionsDe(u).stream().map(p -> p.code).sorted().toList() : null);
    }

    private static String telephone(String saisi) {
        try { return mg.instat.rgph4.domain.service.TelephoneMalgache.normaliser(saisi); }
        catch (IllegalArgumentException e) { throw ErreurMetier.invalide(e.getMessage()); }
    }

    /** Les superviseurs (et l'administrateur) voient les codes des tablettes ; les chefs, agents et contrôleurs non. */
    public boolean voitCodesTablette() {
        return courant.optionnel().map(u -> u.a(Permission.COMPTES_MOT_DE_PASSE)).orElse(false);
    }

    private static String tronquer(String s) { return s == null ? null : s.substring(0, Math.min(s.length(), 500)); }
}
