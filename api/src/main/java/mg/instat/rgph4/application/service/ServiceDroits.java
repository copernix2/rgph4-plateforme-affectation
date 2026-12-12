package mg.instat.rgph4.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import mg.instat.rgph4.domain.entity.Permission;
import mg.instat.rgph4.domain.entity.Role;
import mg.instat.rgph4.domain.entity.RoleParametre;
import mg.instat.rgph4.domain.entity.Utilisateur;
import mg.instat.rgph4.domain.repository.EntreeJournalRepository;
import mg.instat.rgph4.domain.repository.RoleParametreRepository;
import mg.instat.rgph4.domain.repository.UtilisateurRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Rôles et permissions (modèle KATS PRAPS-2) : la matrice des droits est en base, vérifiée par le serveur à chaque requête
 * (le principal recharge les permissions du compte à chaque appel). Les permissions d'un compte = celles de son profil de base
 * (rôle système de même code) + celles de ses rôles supplémentaires.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ServiceDroits {

    public static final String OBJET = "DROITS";

    private final RoleParametreRepository roles;
    private final UtilisateurRepository utilisateurs;
    private final EntreeJournalRepository entrees;
    private final ServiceJournal journal;
    private final UtilisateurCourant courant;

    /** Semence : un rôle système par profil de base, avec les droits décidés le 03/12/2026 ; rejouable (n'écrase rien). */
    @Transactional
    public void semerRolesSysteme() {
        for (Role r : Role.values()) {
            if (roles.findByCode(r.name()).isPresent()) continue;
            roles.save(RoleParametre.builder().code(r.name()).libelle(libelle(r)).systeme(true)
                    .permissions(EnumSet.copyOf(Permission.parDefaut(r))).build());
            log.info("Rôle système « {} » créé avec {} permissions", r.name(), Permission.parDefaut(r).size());
        }
    }

    /** Permissions effectives d'un compte : profil de base + rôles supplémentaires. */
    @Transactional(readOnly = true)
    public Set<Permission> permissionsDe(Utilisateur u) {
        EnumSet<Permission> s = EnumSet.noneOf(Permission.class);
        roles.findByCode(u.getRole().name()).ifPresent(r -> s.addAll(r.getPermissions()));
        if (!u.getRolesSupplementaires().isEmpty()) roles.findAllById(u.getRolesSupplementaires()).forEach(r -> s.addAll(r.getPermissions()));
        return s;
    }

    @Transactional(readOnly = true)
    public List<String> codesRoles(Utilisateur u) {
        if (u.getRolesSupplementaires().isEmpty()) return List.of();
        return roles.findAllById(u.getRolesSupplementaires()).stream().map(RoleParametre::getCode).sorted().toList();
    }

    /** Identifiants des rôles supplémentaires à partir de leurs codes (rôles système exclus : le profil de base suffit). */
    /** Pas de transaction propre : appelé ligne par ligne par l'import, dont le « rôle inconnu » est une erreur de ligne, pas un rollback. */
    public Set<Long> idsDesCodes(List<String> codes, Role profilDeBase) {
        if (codes == null) return null;
        Set<Long> ids = new HashSet<>();
        for (String c : new LinkedHashSet<>(codes)) {
            if (c == null || c.isBlank() || c.equalsIgnoreCase(profilDeBase.name())) continue;
            RoleParametre r = roles.findByCode(c.trim().toUpperCase(Locale.ROOT)).orElseThrow(() -> ErreurMetier.invalide("Rôle inconnu : " + c));
            ids.add(r.getId());
        }
        return ids;
    }

    @Transactional(readOnly = true)
    public Vues.MatriceDroitsVue matrice() {
        List<Vues.PermissionVue> perms = Arrays.stream(Permission.values())
                .map(p -> new Vues.PermissionVue(p.code, p.domaine.name(), p.domaine.libelle, p.libelle, p.sensible, p.verrouillee)).toList();
        Map<String, Integer> parProfil = new HashMap<>();
        Map<Long, Integer> parRole = new HashMap<>();
        for (Utilisateur u : utilisateurs.findAll()) {
            if (!u.isActif()) continue;
            parProfil.merge(u.getRole().name(), 1, Integer::sum);
            u.getRolesSupplementaires().forEach(id -> parRole.merge(id, 1, Integer::sum));
        }
        List<Vues.RoleVue> rs = roles.findAllByOrderBySystemeDescIdAsc().stream().map(r -> new Vues.RoleVue(r.getId(), r.getCode(), r.getLibelle(),
                r.getDescription(), r.isSysteme(), parProfil.getOrDefault(r.getCode(), 0) + parRole.getOrDefault(r.getId(), 0), codes(r.getPermissions()))).toList();
        List<Vues.ChangementDroitsVue> j = entrees.findByObjetTypeOrderByHorodatageDesc(OBJET, PageRequest.of(0, 50)).stream()
                .map(e -> new Vues.ChangementDroitsVue(e.getHorodatage(), e.getUtilisateur(), e.getAction(), e.getObjetId(), e.getDetails())).toList();
        return new Vues.MatriceDroitsVue(perms, rs, j);
    }

    @Transactional
    public Vues.RoleVue creer(Requetes.CreerRole r) {
        String code = r.code().toUpperCase(Locale.ROOT);
        if (roles.findByCode(code).isPresent()) throw ErreurMetier.conflit("Le rôle " + code + " existe déjà");
        RoleParametre role = roles.save(RoleParametre.builder().code(code).libelle(r.libelle().trim()).description(vide(r.description()))
                .permissions(permissions(r.permissions())).build());
        journal.tracer("ROLE_CREE", OBJET, code, Map.of("libelle", role.getLibelle(), "permissions", codes(role.getPermissions())));
        return vue(role);
    }

    @Transactional
    public Vues.RoleVue modifier(Long id, Requetes.ModifierRole r) {
        RoleParametre role = roles.findById(id).orElseThrow(() -> ErreurMetier.introuvable("Rôle introuvable"));
        Set<Permission> nouvelles = permissions(r.permissions());
        if (role.getCode().equals(Role.ADMIN.name())) {
            for (Permission p : Permission.values()) if (p.verrouillee && !nouvelles.contains(p))
                throw ErreurMetier.invalide("La permission " + p.code + " est verrouillée pour le rôle ADMIN");
        }
        Set<Permission> avant = EnumSet.copyOf(role.getPermissions().isEmpty() ? EnumSet.noneOf(Permission.class) : role.getPermissions());
        List<String> ajoutees = nouvelles.stream().filter(p -> !avant.contains(p)).map(p -> p.code).sorted().toList();
        List<String> retirees = avant.stream().filter(p -> !nouvelles.contains(p)).map(p -> p.code).sorted().toList();
        role.setLibelle(r.libelle().trim()); role.setDescription(vide(r.description()));
        role.getPermissions().clear(); role.getPermissions().addAll(nouvelles);
        role.setModifieLe(Instant.now());
        journal.tracer("ROLE_MODIFIE", OBJET, role.getCode(), Map.of("ajoutees", ajoutees, "retirees", retirees, "libelle", role.getLibelle()));
        return vue(role);
    }

    @Transactional
    public void supprimer(Long id) {
        RoleParametre role = roles.findById(id).orElseThrow(() -> ErreurMetier.introuvable("Rôle introuvable"));
        if (role.isSysteme()) throw ErreurMetier.invalide("Un rôle système ne se supprime pas");
        long comptes = utilisateurs.findAll().stream().filter(u -> u.getRolesSupplementaires().contains(id)).count();
        if (comptes > 0) throw ErreurMetier.conflit("Ce rôle est attribué à " + comptes + " compte(s) : retirez-le d'abord");
        roles.delete(role);
        journal.tracer("ROLE_SUPPRIME", OBJET, role.getCode(), Map.of("libelle", role.getLibelle()));
    }

    /** Trace l'attribution de rôles supplémentaires à un compte (changement de droits). */
    public void tracerAttribution(Utilisateur u, Set<Long> avant, Set<Long> apres) {
        if (Objects.equals(avant, apres)) return;
        Map<Long, String> noms = roles.findAll().stream().collect(Collectors.toMap(RoleParametre::getId, RoleParametre::getCode));
        journal.tracer("ROLES_ATTRIBUES", OBJET, u.getLogin(), Map.of(
                "ajoutes", apres.stream().filter(i -> !avant.contains(i)).map(i -> noms.getOrDefault(i, "?")).sorted().toList(),
                "retires", avant.stream().filter(i -> !apres.contains(i)).map(i -> noms.getOrDefault(i, "?")).sorted().toList()));
    }

    private Vues.RoleVue vue(RoleParametre r) {
        return new Vues.RoleVue(r.getId(), r.getCode(), r.getLibelle(), r.getDescription(), r.isSysteme(), 0, codes(r.getPermissions()));
    }

    private static Set<Permission> permissions(List<String> codes) {
        EnumSet<Permission> s = EnumSet.noneOf(Permission.class);
        if (codes == null) return s;
        for (String c : codes) {
            try { s.add(Permission.deCode(c)); } catch (IllegalArgumentException e) { throw ErreurMetier.invalide(e.getMessage()); }
        }
        return s;
    }

    private static List<String> codes(Set<Permission> ps) { return ps.stream().map(p -> p.code).sorted().toList(); }
    private static String vide(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    static String libelle(Role r) {
        return switch (r) {
            case ADMIN -> "Administrateur"; case SUPERVISEUR_NATIONAL -> "Superviseur national"; case SUPERVISEUR_REGIONAL -> "Superviseur régional";
            case SUPERVISEUR_DEPARTEMENTAL -> "Superviseur départemental"; case CONTROLEUR -> "Contrôleur"; case CHEF_EQUIPE -> "Chef d'équipe";
            case AGENT -> "Agent cartographe"; case GEOMATICIEN -> "Géomaticien";
        };
    }
}
