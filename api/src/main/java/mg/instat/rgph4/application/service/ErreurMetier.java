package mg.instat.rgph4.application.service;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/** Erreur fonctionnelle, renvoyée au client avec son statut HTTP et un message en français. */
@Getter
public class ErreurMetier extends RuntimeException {
    private final HttpStatus statut;

    public ErreurMetier(HttpStatus statut, String message) {
        super(message);
        this.statut = statut;
    }

    public static ErreurMetier introuvable(String m) { return new ErreurMetier(HttpStatus.NOT_FOUND, m); }
    public static ErreurMetier invalide(String m) { return new ErreurMetier(HttpStatus.BAD_REQUEST, m); }
    public static ErreurMetier conflit(String m) { return new ErreurMetier(HttpStatus.CONFLICT, m); }
    public static ErreurMetier interdit(String m) { return new ErreurMetier(HttpStatus.FORBIDDEN, m); }
    public static ErreurMetier nonAutorise(String m) { return new ErreurMetier(HttpStatus.UNAUTHORIZED, m); }
}
