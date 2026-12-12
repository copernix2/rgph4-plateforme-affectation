package mg.instat.rgph4.infrastructure.security;

import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.domain.entity.Permission;
import mg.instat.rgph4.domain.entity.Role;
import mg.instat.rgph4.domain.entity.Utilisateur;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/** Utilisateur connecté : permissions (matrice des droits, relues à chaque requête) et périmètre servent au contrôle d'accès. */
public record UtilisateurPrincipal(Long id, String login, String motDePasse, Role role,
                                   Long equipeId, String regionCode, String districtCode, boolean actif, Set<Permission> permissions) implements UserDetails {

    public static UtilisateurPrincipal de(Utilisateur u, Set<Permission> permissions) {
        return new UtilisateurPrincipal(u.getId(), u.getLogin(), u.getMotDePasse(), u.getRole(),
                u.getEquipeId(), u.getRegionCode(), u.getDistrictCode(), u.isActif(), permissions);
    }

    /** Autorités Spring = codes de permission (hasAuthority) ; le profil de base reste exposé en ROLE_ pour les règles de tablette. */
    @Override public Collection<? extends GrantedAuthority> getAuthorities() {
        List<GrantedAuthority> a = new ArrayList<>();
        a.add(new SimpleGrantedAuthority("ROLE_" + role.name()));
        permissions.forEach(p -> a.add(new SimpleGrantedAuthority(p.code)));
        return a;
    }
    @Override public String getPassword() { return motDePasse; }
    @Override public String getUsername() { return login; }
    @Override public boolean isEnabled() { return actif; }

    /** Vue applicative de la session (sans mot de passe ni détail Spring). */
    public UtilisateurSession session() { return new UtilisateurSession(id, login, role, equipeId, regionCode, districtCode, permissions); }

    public boolean estNational() { return session().estNational(); }
    public boolean voitToutLePays() { return session().voitToutLePays(); }
    public boolean estTablette() { return session().estTablette(); }
}
