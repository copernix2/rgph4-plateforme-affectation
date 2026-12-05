package mg.instat.rgph4.application.dto;

import mg.instat.rgph4.domain.entity.Role;

/** Utilisateur connecté vu par la couche application : identité, rôle et périmètre (équipe, région, district), sans détail technique. */
public record UtilisateurSession(Long id, String login, Role role, Long equipeId, String regionCode, String districtCode) {

    /** Agit sur tout le pays (équipes, affectations). */
    public boolean estNational() { return role == Role.ADMIN || role == Role.SUPERVISEUR_NATIONAL; }
    /** Voit tout le pays : les profils nationaux et le géomaticien (lecture seule hors cartes). */
    public boolean voitToutLePays() { return estNational() || role == Role.GEOMATICIEN; }
    /** Profil de tablette : contrôleur, chef d'équipe, agent cartographe. */
    public boolean estTablette() { return role == Role.CONTROLEUR || role == Role.CHEF_EQUIPE || role == Role.AGENT; }
}
