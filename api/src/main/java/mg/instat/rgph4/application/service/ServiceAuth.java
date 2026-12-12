package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.port.UtilisateurCourant;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.JetonRafraichissement;
import mg.instat.rgph4.domain.entity.Utilisateur;
import mg.instat.rgph4.domain.repository.JetonRafraichissementRepository;
import mg.instat.rgph4.domain.repository.UtilisateurRepository;
import mg.instat.rgph4.infrastructure.config.JwtProperties;
import mg.instat.rgph4.infrastructure.security.JwtTokenProvider;
import mg.instat.rgph4.infrastructure.security.UtilisateurPrincipal;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ServiceAuth {

    private static final SecureRandom ALEA = new SecureRandom();

    private final UtilisateurCourant courant;
    private final AuthenticationManager authManager;
    private final UtilisateurRepository utilisateurs;
    private final JetonRafraichissementRepository jetons;
    private final JwtTokenProvider jwt;
    private final JwtProperties jwtProps;
    private final PasswordEncoder encodeur;
    private final ServiceJournal journal;
    private final ServiceUtilisateur serviceUtilisateur;
    /** 10 échecs par login (50 par adresse) en 15 minutes, puis refus (429) jusqu'à la fin de la fenêtre (bean partagé avec la gestion des comptes). */
    private final mg.instat.rgph4.domain.service.CompteurEchecsConnexion echecs;
    /** Délai, en jours, pour changer un mot de passe initial (création ou réinitialisation par un superviseur) sur un compte web. */
    @org.springframework.beans.factory.annotation.Value("${app.securite.mdp-initial-jours:14}")
    private int mdpInitialJours = 14;

    @Transactional
    public Vues.Jetons connecter(Requetes.Connexion r, String appareil) { return connecter(r, appareil, null); }

    @Transactional
    public Vues.Jetons connecter(Requetes.Connexion r, String appareil, String adresse) {
        String login = r.login().trim().toLowerCase();
        String cleAdresse = adresse == null || adresse.isBlank() ? null : "@" + adresse.trim();
        java.util.Optional<java.time.Duration> blocage = echecs.blocage(login).or(() -> cleAdresse == null ? java.util.Optional.empty() : echecs.blocage(cleAdresse));
        if (blocage.isPresent()) {
            journal.tracerPour(login, "CONNEXION_BLOQUEE", "UTILISATEUR", null, Map.of("secondes", blocage.get().toSeconds()));
            throw new ErreurMetier(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS,
                    "Trop de tentatives : réessayez dans " + Math.max(1, blocage.get().toMinutes() + 1) + " minute(s)");
        }
        try {
            var auth = authManager.authenticate(new UsernamePasswordAuthenticationToken(login, r.motDePasse()));
            UtilisateurPrincipal p = (UtilisateurPrincipal) auth.getPrincipal();
            Utilisateur u = utilisateurs.findById(p.id()).orElseThrow();
            if (motDePasseInitialExpire(u)) {
                journal.tracerPour(login, "CONNEXION_MDP_EXPIRE", "UTILISATEUR", u.getId(), null);
                throw new ErreurMetier(org.springframework.http.HttpStatus.FORBIDDEN,
                        "Mot de passe initial expiré : demandez une réinitialisation à votre superviseur ou utilisez « Mot de passe oublié »");
            }
            u.setDerniereConnexion(Instant.now());
            echecs.succes(login);
            journal.tracerPour(login, "CONNEXION", "UTILISATEUR", u.getId(), null);
            return emettre(u, appareil);
        } catch (AuthenticationException e) {
            int restants = echecs.echec(login, cleAdresse);
            journal.tracerPour(login, "CONNEXION_ECHEC", "UTILISATEUR", null, Map.of("motif", e.getClass().getSimpleName(), "essaisRestants", restants));
            throw e;
        }
    }

    @Transactional
    public Vues.Jetons rafraichir(String jetonBrut, String appareil) {
        JetonRafraichissement j = jetons.findByJetonHash(hacher(jetonBrut))
                .orElseThrow(() -> ErreurMetier.nonAutorise("Session expirée, reconnectez-vous"));
        if (j.isRevoque() || j.getExpireLe().isBefore(Instant.now())) throw ErreurMetier.nonAutorise("Session expirée, reconnectez-vous");
        Utilisateur u = utilisateurs.findById(j.getUtilisateurId()).orElseThrow(() -> ErreurMetier.nonAutorise("Compte supprimé"));
        if (!u.isActif()) throw ErreurMetier.nonAutorise("Compte désactivé");
        j.setRevoque(true); // rotation : un jeton de rafraichissement ne sert qu'une fois
        return emettre(u, appareil);
    }

    @Transactional
    public void deconnecter(String jetonBrut) {
        if (jetonBrut != null) jetons.findByJetonHash(hacher(jetonBrut)).ifPresent(j -> j.setRevoque(true));
        journal.tracer("DECONNEXION", "UTILISATEUR", courant.utilisateur().id(), null);
    }

    @Transactional
    public void changerMotDePasse(Requetes.ChangerMotDePasse r) {
        Utilisateur u = utilisateurs.findById(courant.utilisateur().id()).orElseThrow();
        if (!encodeur.matches(r.ancien(), u.getMotDePasse())) throw ErreurMetier.invalide("Ancien mot de passe incorrect");
        serviceUtilisateur.appliquerMotDePasse(u, r.nouveau());
        u.setMdpAChanger(false);
        journal.tracer("MOT_DE_PASSE_CHANGE", "UTILISATEUR", u.getId(), null);
    }

    /** Un mot de passe initial (drapeau « à changer ») non changé après le délai configuré bloque la connexion des comptes web. */
    boolean motDePasseInitialExpire(Utilisateur u) {
        if (!u.isMdpAChanger() || mdpInitialJours <= 0) return false;
        Instant depuis = u.getMdpModifieLe() != null ? u.getMdpModifieLe() : u.getCreeLe();
        return depuis != null && depuis.plus(java.time.Duration.ofDays(mdpInitialJours)).isBefore(Instant.now());
    }

    private Vues.Jetons emettre(Utilisateur u, String appareil) {
        byte[] b = new byte[32];
        ALEA.nextBytes(b);
        String brut = Base64.getUrlEncoder().withoutPadding().encodeToString(b);
        jetons.save(JetonRafraichissement.builder().jetonHash(hacher(brut)).utilisateurId(u.getId())
                .expireLe(Instant.now().plusMillis(jwtProps.refreshExpiration()))
                .appareil(appareil == null ? null : appareil.substring(0, Math.min(200, appareil.length()))).build());
        return new Vues.Jetons(jwt.genererJetonAcces(UtilisateurPrincipal.de(u, java.util.Set.of())), brut, "Bearer",
                jwt.dureeAccesSecondes(), serviceUtilisateur.vue(u));
    }

    static String hacher(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
