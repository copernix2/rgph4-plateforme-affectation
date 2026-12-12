package mg.instat.rgph4.application.service;

import mg.instat.rgph4.domain.entity.Role;
import mg.instat.rgph4.infrastructure.security.UtilisateurPrincipal;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** Place un utilisateur connecté dans le contexte de sécurité, pour les tests des services qui lisent {@code UtilisateurCourant}. */
final class SessionTest {
    private SessionTest() {}

    static UtilisateurPrincipal connecter(Role role, Long equipeId, String region, String district) {
        UtilisateurPrincipal u = new UtilisateurPrincipal(1L, role.name().toLowerCase() + ".test", "x", role, equipeId, region, district, true, mg.instat.rgph4.domain.entity.Permission.parDefaut(role));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(u, null, u.getAuthorities()));
        return u;
    }

    static void deconnecter() { SecurityContextHolder.clearContext(); }
}
