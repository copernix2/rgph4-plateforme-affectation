package mg.instat.rgph4.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.Equipe;
import mg.instat.rgph4.domain.entity.Role;
import mg.instat.rgph4.domain.entity.Utilisateur;
import mg.instat.rgph4.domain.repository.EquipeRepository;
import mg.instat.rgph4.domain.repository.JetonRafraichissementRepository;
import mg.instat.rgph4.domain.repository.RegionRepository;
import mg.instat.rgph4.domain.repository.UtilisateurRepository;
import mg.instat.rgph4.infrastructure.csweb.ClientCsweb;
import mg.instat.rgph4.infrastructure.security.Courant;
import mg.instat.rgph4.infrastructure.security.UtilisateurPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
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

    private final UtilisateurRepository utilisateurs;
    private final EquipeRepository equipes;
    private final RegionRepository regions;
    private final mg.instat.rgph4.domain.repository.DistrictRepository districts;
    private final JetonRafraichissementRepository jetons;
    private final PasswordEncoder encodeur;
    private final ClientCsweb csweb;
    private final ServiceJournal journal;
    private final ServicePerimetre perimetre;

    @Transactional(readOnly = true)
    public List<Vues.UtilisateurVue> lister(Long equipeId) {
        UtilisateurPrincipal u = Courant.utilisateur();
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
        String login = r.login().toLowerCase();
        if (utilisateurs.existsByLoginIgnoreCase(login)) throw ErreurMetier.conflit("Le login " + login + " existe déjà");
        verifierRattachement(r.role(), r.equipeId(), r.regionCode(), r.districtCode(), null);
        Utilisateur u = Utilisateur.builder().login(login).nom(r.nom()).prenom(r.prenom()).telephone(r.telephone())
                .email(r.email()).role(r.role()).equipeId(r.equipeId()).regionCode(regionDe(r.role(), r.equipeId(), r.regionCode(), r.districtCode()))
                .districtCode(districtDe(r.role(), r.equipeId(), r.districtCode()))
                .phase(r.equipeId() == null ? null : equipes.findById(r.equipeId()).map(Equipe::getPhase).orElse(null))
                .motDePasse(encodeur.encode(r.motDePasse())).build();
        utilisateurs.save(u);
        synchroniserCsweb(u, r.motDePasse());
        journal.tracer("UTILISATEUR_CREE", "UTILISATEUR", u.getId(), Map.of("login", login, "role", r.role().name()));
        return vue(u);
    }

    @Transactional
    public Vues.UtilisateurVue modifier(Long id, Requetes.ModifierUtilisateur r) {
        Utilisateur u = utilisateurs.findById(id).orElseThrow(() -> ErreurMetier.introuvable("Compte introuvable"));
        verifierDroitSurRole(u.getRole());
        verifierDroitSurRole(r.role());
        verifierRattachement(r.role(), r.equipeId(), r.regionCode(), r.districtCode(), u.getId());
        boolean etaitActif = u.isActif();
        u.setNom(r.nom()); u.setPrenom(r.prenom()); u.setTelephone(r.telephone()); u.setEmail(r.email());
        u.setRole(r.role()); u.setEquipeId(r.equipeId()); u.setRegionCode(regionDe(r.role(), r.equipeId(), r.regionCode(), r.districtCode()));
        u.setDistrictCode(districtDe(r.role(), r.equipeId(), r.districtCode()));
        if (r.actif() != null) u.setActif(r.actif());
        if (u.getId().equals(Courant.utilisateur().id()) && !u.isActif()) throw ErreurMetier.invalide("Vous ne pouvez pas désactiver votre propre compte");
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
        verifierDroitSurRole(u.getRole());
        appliquerMotDePasse(u, motDePasse);
        jetons.revoquerTous(u.getId());
        journal.tracer("MOT_DE_PASSE_REINITIALISE", "UTILISATEUR", u.getId(), null);
        return vue(u);
    }

    /** Change le mot de passe et le pousse vers CSWeb pour les comptes de tablette. */
    @Transactional
    public void appliquerMotDePasse(Utilisateur u, String motDePasse) {
        u.setMotDePasse(encodeur.encode(motDePasse));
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

    private void supprimerCsweb(Utilisateur u) {
        try {
            csweb.supprimerCompte(u.getLogin());
            u.setCswebSynchroLe(Instant.now());
            u.setCswebErreur(null);
        } catch (RuntimeException e) {
            u.setCswebErreur(tronquer("Suppression du compte tablette impossible : " + e.getMessage()));
        }
    }

    /** ADMIN gère tous les comptes ; le superviseur national gère tous les comptes sauf ADMIN et superviseur national. */
    private void verifierDroitSurRole(Role cible) {
        Role moi = Courant.utilisateur().role();
        if (moi == Role.ADMIN) return;
        if (moi == Role.SUPERVISEUR_NATIONAL && cible != Role.ADMIN && cible != Role.SUPERVISEUR_NATIONAL) return;
        throw ErreurMetier.interdit("Votre rôle ne permet pas de gérer un compte " + cible);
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

    public Vues.UtilisateurVue vue(Utilisateur u) { return vue(u, codesEquipes()); }

    private Vues.UtilisateurVue vue(Utilisateur u, Map<Long, String> codes) {
        return new Vues.UtilisateurVue(u.getId(), u.getLogin(), u.getNom(), u.getPrenom(), u.getTelephone(), u.getEmail(),
                u.getRole(), u.getEquipeId(), u.getEquipeId() == null ? null : codes.get(u.getEquipeId()), u.getPhase(), u.getRegionCode(), u.getDistrictCode(),
                u.isActif(), u.getCswebSynchroLe(), u.getCswebErreur(), u.getDerniereConnexion());
    }

    private static String tronquer(String s) { return s == null ? null : s.substring(0, Math.min(s.length(), 500)); }
}
