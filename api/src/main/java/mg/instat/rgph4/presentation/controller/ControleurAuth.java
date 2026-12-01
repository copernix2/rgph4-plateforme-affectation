package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceAuth;
import mg.instat.rgph4.application.service.ServiceUtilisateur;
import mg.instat.rgph4.domain.repository.UtilisateurRepository;
import mg.instat.rgph4.infrastructure.security.Courant;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Authentification")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class ControleurAuth {

    private final ServiceAuth auth;
    private final ServiceUtilisateur serviceUtilisateur;
    private final UtilisateurRepository utilisateurs;

    @PostMapping("/login")
    public Vues.Jetons connexion(@Valid @RequestBody Requetes.Connexion r, @RequestHeader(value = "User-Agent", required = false) String ua) {
        return auth.connecter(r, ua);
    }

    @PostMapping("/refresh")
    public Vues.Jetons rafraichir(@Valid @RequestBody Requetes.Rafraichir r, @RequestHeader(value = "User-Agent", required = false) String ua) {
        return auth.rafraichir(r.jetonRafraichissement(), ua);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> deconnexion(@RequestBody(required = false) Requetes.Rafraichir r) {
        auth.deconnecter(r == null ? null : r.jetonRafraichissement());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public Vues.UtilisateurVue moi() {
        return serviceUtilisateur.vue(utilisateurs.findById(Courant.utilisateur().id()).orElseThrow());
    }

    @PostMapping("/mot-de-passe")
    public ResponseEntity<Void> changerMotDePasse(@Valid @RequestBody Requetes.ChangerMotDePasse r) {
        auth.changerMotDePasse(r);
        return ResponseEntity.noContent().build();
    }
}
