package mg.instat.rgph4.application.dto;

import mg.instat.rgph4.domain.entity.Permission;
import mg.instat.rgph4.domain.entity.Role;

import java.util.Set;

/**
 * Utilisateur connecté vu par la couche application : identité, profil de base, permissions effectives (matrice des droits)
 * et périmètre (équipe, région, district), sans détail technique.
 * Le périmètre ne dépend plus du rôle mais du rattachement : aucune région, aucun district, aucune équipe = tout le pays
 * (comme les pays cochés de KATS : aucune coche = tous).
 */
public record UtilisateurSession(Long id, String login, Role role, Long equipeId, String regionCode, String districtCode, Set<Permission> permissions) {

    /** Session avec les droits par défaut du profil de base (tests, tâches de fond). */
    public UtilisateurSession(Long id, String login, Role role, Long equipeId, String regionCode, String districtCode) {
        this(id, login, role, equipeId, regionCode, districtCode, Permission.parDefaut(role));
    }

    public boolean a(Permission p) { return permissions != null && permissions.contains(p); }

    /** Agit sur tout le pays : compte sans rattachement territorial ni équipe (profils nationaux, géomaticien). */
    public boolean estNational() { return voitToutLePays(); }
    /** Voit tout le pays : aucun rattachement (région, district, équipe) et pas un profil de tablette. */
    public boolean voitToutLePays() { return !estTablette() && equipeId == null && regionCode == null && districtCode == null; }
    /** Profil de tablette : contrôleur, chef d'équipe, agent cartographe. */
    public boolean estTablette() { return role == Role.CONTROLEUR || role == Role.CHEF_EQUIPE || role == Role.AGENT; }
}
