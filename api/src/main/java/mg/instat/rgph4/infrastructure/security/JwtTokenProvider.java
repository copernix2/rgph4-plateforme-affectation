package mg.instat.rgph4.infrastructure.security;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.infrastructure.config.JwtProperties;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/** Jeton d'accès JWT signé HS256 (même bibliothèque que Nujum). Le jeton de rafraichissement est opaque et stocké haché en base. */
@Component
@RequiredArgsConstructor
public class JwtTokenProvider {

    private final JwtProperties props;

    private SecretKey cle() {
        return Keys.hmacShaKeyFor(props.secret().getBytes(StandardCharsets.UTF_8));
    }

    public String genererJetonAcces(UtilisateurPrincipal u) {
        Date maintenant = new Date();
        return Jwts.builder()
                .subject(u.login())
                .claim("role", u.role().name())
                .issuedAt(maintenant)
                .expiration(new Date(maintenant.getTime() + props.expiration()))
                .signWith(cle())
                .compact();
    }

    /** Renvoie le login, ou null si le jeton est invalide ou expiré. */
    public String loginDuJeton(String jeton) {
        try {
            return Jwts.parser().verifyWith(cle()).build().parseSignedClaims(jeton).getPayload().getSubject();
        } catch (JwtException | IllegalArgumentException e) {
            return null;
        }
    }

    public long dureeAccesSecondes() { return props.expiration() / 1000; }
}
