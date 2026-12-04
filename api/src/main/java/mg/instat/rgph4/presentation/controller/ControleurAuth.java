package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceAuth;
import mg.instat.rgph4.application.service.ServiceUtilisateur;
import mg.instat.rgph4.domain.repository.UtilisateurRepository;
import jakarta.servlet.http.HttpServletRequest;
import mg.instat.rgph4.application.service.ErreurMetier;
import mg.instat.rgph4.infrastructure.config.JwtProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Authentification")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class ControleurAuth {

    private final mg.instat.rgph4.application.port.UtilisateurCourant courant;
    private final ServiceAuth auth;
    private final mg.instat.rgph4.application.service.ServiceMotDePasse motsDePasse;
    private final ServiceUtilisateur serviceUtilisateur;
    private final UtilisateurRepository utilisateurs;
    private final JwtProperties jwt;

    /** Jeton de rafraichissement aussi posé en cookie HttpOnly (l'interface ne le garde plus dans le navigateur) ; le corps le
     *  renvoie encore pour les clients hors navigateur (scripts, tests). */
    public static final String COOKIE = "rgph4_refresh";

    @PostMapping("/login")
    public ResponseEntity<Vues.Jetons> connexion(@Valid @RequestBody Requetes.Connexion r, HttpServletRequest req) {
        Vues.Jetons j = auth.connecter(r, req.getHeader("User-Agent"), adresse(req));
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, cookie(j.jetonRafraichissement(), jwt.refreshExpiration() / 1000).toString()).body(j);
    }

    @PostMapping("/refresh")
    public ResponseEntity<Vues.Jetons> rafraichir(@RequestBody(required = false) Requetes.Rafraichir r,
                                                  @CookieValue(name = COOKIE, required = false) String cookie, HttpServletRequest req) {
        String brut = r != null && r.jetonRafraichissement() != null && !r.jetonRafraichissement().isBlank() ? r.jetonRafraichissement() : cookie;
        if (brut == null) throw ErreurMetier.nonAutorise("Session expirée, reconnectez-vous");
        Vues.Jetons j = auth.rafraichir(brut, req.getHeader("User-Agent"));
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, cookie(j.jetonRafraichissement(), jwt.refreshExpiration() / 1000).toString()).body(j);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> deconnexion(@RequestBody(required = false) Requetes.Rafraichir r, @CookieValue(name = COOKIE, required = false) String cookie) {
        auth.deconnecter(r != null && r.jetonRafraichissement() != null ? r.jetonRafraichissement() : cookie);
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie("", 0).toString()).build();
    }

    private static ResponseCookie cookie(String valeur, long maxAgeSecondes) {
        return ResponseCookie.from(COOKIE, valeur).httpOnly(true).secure(true).sameSite("Strict").path("/api/auth").maxAge(maxAgeSecondes).build();
    }

    /** Adresse du client derrière Nginx : dernier élément de X-Forwarded-For (ajouté par Nginx, non falsifiable), sinon adresse distante. */
    private static String adresse(HttpServletRequest req) {
        String xff = req.getHeader("X-Forwarded-For");
        if (xff == null || xff.isBlank()) return req.getRemoteAddr();
        String[] parts = xff.split(",");
        return parts[parts.length - 1].trim();
    }

    @GetMapping("/me")
    public Vues.UtilisateurVue moi() {
        return serviceUtilisateur.vue(utilisateurs.findById(courant.utilisateur().id()).orElseThrow());
    }

    /** Mot de passe oublié (G17) : réponse identique que le compte existe ou non. */
    @PostMapping("/mot-de-passe-oublie")
    public Vues.DemandeReinitialisation motDePasseOublie(@Valid @RequestBody Requetes.MotDePasseOublie r, HttpServletRequest req) {
        return motsDePasse.demander(r.identifiant(), adresse(req));
    }

    @GetMapping("/reinitialiser/{jeton}")
    public Vues.JetonReinitialisationVue verifierJeton(@PathVariable String jeton) { return motsDePasse.verifier(jeton); }

    @PostMapping("/reinitialiser")
    public ResponseEntity<Void> reinitialiser(@Valid @RequestBody Requetes.Reinitialiser r) {
        motsDePasse.reinitialiser(r.jeton(), r.motDePasse());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/mot-de-passe")
    public ResponseEntity<Void> changerMotDePasse(@Valid @RequestBody Requetes.ChangerMotDePasse r) {
        auth.changerMotDePasse(r);
        return ResponseEntity.noContent().build();
    }
}
