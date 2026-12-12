package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import mg.instat.rgph4.domain.service.CodeTablette;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Outils du niveau central ouverts à tous les profils connectés (10/12/2026). */
@Tag(name = "Outils")
@RestController
@RequestMapping("/api/outils")
@PreAuthorize("hasAuthority('code_tablette.lire')")
public class ControleurOutils {

    public record ReponseCodeTablette(String code, String reponse) {}

    /** Réponse au code de réinitialisation affiché par la tablette (« Effacer la configuration » dans CARTO2027). */
    @GetMapping("/code-tablette")
    public ReponseCodeTablette codeTablette(@RequestParam String code) {
        if (!CodeTablette.valide(code)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le code de la tablette compte 4 chiffres");
        String c = code.replace(" ", "");
        return new ReponseCodeTablette(c, CodeTablette.reponse(c));
    }
}
