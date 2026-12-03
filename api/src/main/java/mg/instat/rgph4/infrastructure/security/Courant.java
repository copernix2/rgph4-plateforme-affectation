package mg.instat.rgph4.infrastructure.security;

import mg.instat.rgph4.application.service.ErreurMetier;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Accès à l'utilisateur connecté. */
public final class Courant {
    private Courant() {}

    public static UtilisateurPrincipal utilisateur() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a != null && a.getPrincipal() instanceof UtilisateurPrincipal u) return u;
        throw ErreurMetier.nonAutorise("Session absente ou expirée");
    }

    /** Rôle de l'utilisateur connecté, ou null hors session (connexion, tâches de fond). */
    public static mg.instat.rgph4.domain.entity.Role roleOuNull() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a != null && a.getPrincipal() instanceof UtilisateurPrincipal u ? u.role() : null;
    }

    public static String loginOuNull() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a != null && a.getPrincipal() instanceof UtilisateurPrincipal u ? u.login() : null;
    }
}
