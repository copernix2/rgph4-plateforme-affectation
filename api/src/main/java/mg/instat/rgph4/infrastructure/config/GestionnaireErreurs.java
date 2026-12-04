package mg.instat.rgph4.infrastructure.config;

import lombok.extern.slf4j.Slf4j;
import mg.instat.rgph4.application.service.ErreurMetier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@RestControllerAdvice
public class GestionnaireErreurs {

    @ExceptionHandler(ErreurMetier.class)
    ResponseEntity<Map<String, Object>> metier(ErreurMetier e) {
        return ResponseEntity.status(e.getStatut()).body(Map.of("message", e.getMessage()));
    }

    @ExceptionHandler({BadCredentialsException.class, DisabledException.class})
    ResponseEntity<Map<String, Object>> identifiants(Exception e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Identifiant ou mot de passe incorrect, ou compte désactivé"));
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<Map<String, Object>> refus(AccessDeniedException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("message", "Votre rôle ne permet pas cette action"));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, Object>> validation(MethodArgumentNotValidException e) {
        String champs = e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + " : " + f.getDefaultMessage()).collect(Collectors.joining(" ; "));
        return ResponseEntity.badRequest().body(Map.of("message", "Données invalides : " + champs));
    }

    /** Fichier MBTiles présent mais illisible : 503 sans cache, pour que le navigateur réessaie une fois le disque réparé. */
    @ExceptionHandler(mg.instat.rgph4.infrastructure.carte.LecteurMbtiles.LectureMbtilesException.class)
    public ResponseEntity<Map<String, String>> mbtiles(mg.instat.rgph4.infrastructure.carte.LecteurMbtiles.LectureMbtilesException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).cacheControl(org.springframework.http.CacheControl.noStore()).body(Map.of("message", e.getMessage()));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<Map<String, Object>> taille(MaxUploadSizeExceededException e) {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body(Map.of("message", "Fichier trop volumineux"));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Map<String, Object>> integrite(DataIntegrityViolationException e) {
        log.warn("Violation d'intégrité : {}", e.getMostSpecificCause().getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("message", "Opération refusée : elle contredit une donnée existante"));
    }
}
