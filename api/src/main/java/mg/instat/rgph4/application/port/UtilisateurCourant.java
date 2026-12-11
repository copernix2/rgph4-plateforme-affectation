package mg.instat.rgph4.application.port;

import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.service.ErreurMetier;
import mg.instat.rgph4.domain.entity.Role;

import java.util.Optional;

/** Accès à l'utilisateur connecté ; l'implémentation (contexte de sécurité Spring) est dans l'infrastructure. */
public interface UtilisateurCourant {

    /** Utilisateur connecté, ou vide hors session (connexion, tâches de fond). */
    Optional<UtilisateurSession> optionnel();

    /** Utilisateur connecté ; 401 s'il n'y a pas de session. */
    default UtilisateurSession utilisateur() {
        return optionnel().orElseThrow(() -> ErreurMetier.nonAutorise("Session absente ou expirée"));
    }

    default Role roleOuNull() { return optionnel().map(UtilisateurSession::role).orElse(null); }

    default String loginOuNull() { return optionnel().map(UtilisateurSession::login).orElse(null); }
}
