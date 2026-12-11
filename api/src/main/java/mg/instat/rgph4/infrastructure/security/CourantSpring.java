package mg.instat.rgph4.infrastructure.security;

import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** Utilisateur connecté lu dans le contexte de sécurité Spring (posé par le filtre JWT). */
@Component
public class CourantSpring implements UtilisateurCourant {
    @Override public Optional<UtilisateurSession> optionnel() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a != null && a.getPrincipal() instanceof UtilisateurPrincipal u ? Optional.of(u.session()) : Optional.empty();
    }
}
