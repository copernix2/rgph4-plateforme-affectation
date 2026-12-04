package mg.instat.rgph4.infrastructure.security;

import mg.instat.rgph4.domain.entity.Role;
import mg.instat.rgph4.domain.entity.Utilisateur;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

/** Utilisateur connecté : rôle et périmètre (équipe, région) servent au contrôle d'accès. */
public record UtilisateurPrincipal(Long id, String login, String motDePasse, Role role,
                                   Long equipeId, String regionCode, String districtCode, boolean actif) implements UserDetails {

    public static UtilisateurPrincipal de(Utilisateur u) {
        return new UtilisateurPrincipal(u.getId(), u.getLogin(), u.getMotDePasse(), u.getRole(),
                u.getEquipeId(), u.getRegionCode(), u.getDistrictCode(), u.isActif());
    }

    @Override public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }
    @Override public String getPassword() { return motDePasse; }
    @Override public String getUsername() { return login; }
    @Override public boolean isEnabled() { return actif; }

    /** Agit sur tout le pays (équipes, affectations). */
    public boolean estNational() { return role == Role.ADMIN || role == Role.SUPERVISEUR_NATIONAL; }
    /** Voit tout le pays : les profils nationaux et le géomaticien (lecture seule hors cartes). */
    public boolean voitToutLePays() { return estNational() || role == Role.GEOMATICIEN; }
    /** Profil de tablette : contrôleur, chef d'équipe, agent cartographe. */
    public boolean estTablette() { return role == Role.CONTROLEUR || role == Role.CHEF_EQUIPE || role == Role.AGENT; }
}
