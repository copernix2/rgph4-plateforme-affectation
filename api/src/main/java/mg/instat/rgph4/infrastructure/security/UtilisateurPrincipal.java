package mg.instat.rgph4.infrastructure.security;

import mg.instat.rgph4.application.dto.UtilisateurSession;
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

    /** Vue applicative de la session (sans mot de passe ni détail Spring). */
    public UtilisateurSession session() { return new UtilisateurSession(id, login, role, equipeId, regionCode, districtCode); }

    public boolean estNational() { return session().estNational(); }
    public boolean voitToutLePays() { return session().voitToutLePays(); }
    public boolean estTablette() { return session().estTablette(); }
}
