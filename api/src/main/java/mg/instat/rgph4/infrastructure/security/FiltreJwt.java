package mg.instat.rgph4.infrastructure.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class FiltreJwt extends OncePerRequestFilter {

    private final JwtTokenProvider jwt;
    private final ServiceDetailsUtilisateur details;

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse rep, FilterChain chaine)
            throws ServletException, IOException {
        String entete = req.getHeader("Authorization");
        if (entete != null && entete.startsWith("Bearer ")) {
            String login = jwt.loginDuJeton(entete.substring(7));
            if (login != null) {
                try {
                    UtilisateurPrincipal u = (UtilisateurPrincipal) details.loadUserByUsername(login);
                    if (u.actif()) {
                        SecurityContextHolder.getContext().setAuthentication(
                                new UsernamePasswordAuthenticationToken(u, null, u.getAuthorities()));
                    }
                } catch (UsernameNotFoundException ignore) {
                    // compte supprimé depuis l'émission du jeton : requête anonyme
                }
            }
        }
        chaine.doFilter(req, rep);
    }
}
