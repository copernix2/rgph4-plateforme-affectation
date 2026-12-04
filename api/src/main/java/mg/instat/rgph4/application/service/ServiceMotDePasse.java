package mg.instat.rgph4.application.service;

import lombok.extern.slf4j.Slf4j;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.EmetteurAlertes;
import mg.instat.rgph4.domain.entity.JetonReinitialisation;
import mg.instat.rgph4.domain.entity.Role;
import mg.instat.rgph4.domain.entity.Utilisateur;
import mg.instat.rgph4.domain.repository.JetonRafraichissementRepository;
import mg.instat.rgph4.domain.repository.JetonReinitialisationRepository;
import mg.instat.rgph4.domain.repository.UtilisateurRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Réinitialisation du mot de passe par lien envoyé par courriel (sprint G17). Réservée aux comptes web (pas aux comptes de
 * tablette, dont le code est géré par le superviseur) qui ont une adresse. Le jeton n'est stocké que haché, ne sert qu'une
 * fois et expire après {@code app.securite.reinitialisation-minutes}. La réponse de la demande ne révèle jamais si le
 * compte existe ; elle dit seulement si un canal courriel est configuré.
 */
@Slf4j
@Service
public class ServiceMotDePasse {

    private static final Set<Role> ROLES_TABLETTE = EnumSet.of(Role.CONTROLEUR, Role.CHEF_EQUIPE, Role.AGENT);
    private static final SecureRandom ALEA = new SecureRandom();

    private final UtilisateurRepository utilisateurs;
    private final JetonReinitialisationRepository jetons;
    private final JetonRafraichissementRepository sessions;
    private final ServiceUtilisateur serviceUtilisateur;
    private final ServiceJournal journal;
    private final List<EmetteurAlertes> emetteurs;
    private final Clock horloge;
    private final String urlAppli;
    private final int validiteMinutes;

    public ServiceMotDePasse(UtilisateurRepository utilisateurs, JetonReinitialisationRepository jetons,
                             JetonRafraichissementRepository sessions, ServiceUtilisateur serviceUtilisateur, ServiceJournal journal,
                             List<EmetteurAlertes> emetteurs, Clock horloge,
                             @Value("${app.url:}") String urlAppli,
                             @Value("${app.securite.reinitialisation-minutes:60}") int validiteMinutes) {
        this.utilisateurs = utilisateurs; this.jetons = jetons; this.sessions = sessions; this.serviceUtilisateur = serviceUtilisateur;
        this.journal = journal; this.emetteurs = emetteurs; this.horloge = horloge;
        this.urlAppli = urlAppli == null ? "" : urlAppli.replaceAll("/+$", ""); this.validiteMinutes = validiteMinutes;
    }

    /** Canal courriel disponible (serveur SMTP configuré). */
    public boolean courrielDisponible() {
        return emetteurs.stream().anyMatch(e -> "courriel".equals(e.canal()) && e.actif());
    }

    /** Demande par login ou adresse : réponse identique que le compte existe ou non. */
    @Transactional
    public Vues.DemandeReinitialisation demander(String identifiant, String adresse) {
        boolean courriel = courrielDisponible();
        String id = identifiant == null ? "" : identifiant.trim().toLowerCase();
        String message = courriel
                ? "Si un compte web correspond et possède une adresse, un lien de réinitialisation valable " + validiteMinutes + " minutes vient d'être envoyé."
                : "Aucun serveur de courriel n'est configuré : demandez la réinitialisation à votre superviseur.";
        if (!courriel || id.isEmpty()) return new Vues.DemandeReinitialisation(courriel, message);
        Optional<Utilisateur> trouve = utilisateurs.findByLoginIgnoreCase(id);
        if (trouve.isEmpty() && id.contains("@")) trouve = utilisateurs.findFirstByEmailIgnoreCase(id);
        Utilisateur u = trouve.orElse(null);
        if (u == null || !u.isActif() || ROLES_TABLETTE.contains(u.getRole()) || u.getEmail() == null || !u.getEmail().contains("@")) {
            journal.tracerPour(id, "MDP_OUBLIE_IGNORE", "UTILISATEUR", u == null ? null : u.getId(), null);
            return new Vues.DemandeReinitialisation(true, message);
        }
        Instant maintenant = horloge.instant();
        jetons.invaliderTous(u.getId(), maintenant);
        byte[] b = new byte[32];
        ALEA.nextBytes(b);
        String brut = Base64.getUrlEncoder().withoutPadding().encodeToString(b);
        jetons.save(JetonReinitialisation.builder().utilisateurId(u.getId()).jetonHash(ServiceAuth.hacher(brut))
                .expireLe(maintenant.plus(Duration.ofMinutes(validiteMinutes))).creeLe(maintenant)
                .adresse(adresse == null ? null : adresse.substring(0, Math.min(64, adresse.length()))).build());
        String lien = urlAppli + "/reinitialiser?jeton=" + brut;
        String texte = "Bonjour " + (u.getPrenom() == null ? "" : u.getPrenom() + " ") + u.getNom() + ",\n\n"
                + "Une réinitialisation du mot de passe de votre compte " + u.getLogin() + " a été demandée sur la plateforme RGPH-4.\n"
                + "Pour choisir un nouveau mot de passe, ouvrez ce lien (valable " + validiteMinutes + " minutes, utilisable une seule fois) :\n\n"
                + lien + "\n\nSi vous n'êtes pas à l'origine de cette demande, ignorez ce message : votre mot de passe reste inchangé.";
        boolean envoye = false;
        for (EmetteurAlertes em : emetteurs) {
            if (!"courriel".equals(em.canal()) || !em.actif()) continue;
            try { em.envoyer("RGPH-4 : réinitialisation de votre mot de passe", texte, List.of(u.getEmail().trim())); envoye = true; }
            catch (Exception e) { log.warn("Envoi du lien de réinitialisation impossible pour {} : {}", u.getLogin(), e.getMessage()); }
        }
        journal.tracerPour(u.getLogin(), envoye ? "MDP_OUBLIE_LIEN_ENVOYE" : "MDP_OUBLIE_ENVOI_ECHEC", "UTILISATEUR", u.getId(), Map.of("expireMinutes", validiteMinutes));
        return new Vues.DemandeReinitialisation(true, message);
    }

    /** Vérifie un jeton (page de réinitialisation) sans le consommer. */
    @Transactional(readOnly = true)
    public Vues.JetonReinitialisationVue verifier(String brut) {
        return jeton(brut).map(j -> new Vues.JetonReinitialisationVue(true,
                        utilisateurs.findById(j.getUtilisateurId()).map(Utilisateur::getLogin).orElse(null), j.getExpireLe()))
                .orElse(new Vues.JetonReinitialisationVue(false, null, null));
    }

    /** Consomme le jeton, pose le nouveau mot de passe et ferme les sessions ouvertes. */
    @Transactional
    public void reinitialiser(String brut, String motDePasse) {
        JetonReinitialisation j = jeton(brut).orElseThrow(() -> ErreurMetier.invalide("Lien de réinitialisation invalide ou expiré"));
        Utilisateur u = utilisateurs.findById(j.getUtilisateurId()).filter(Utilisateur::isActif)
                .orElseThrow(() -> ErreurMetier.invalide("Lien de réinitialisation invalide ou expiré"));
        serviceUtilisateur.verifierMotDePasse(u.getRole(), motDePasse);
        serviceUtilisateur.appliquerMotDePasse(u, motDePasse);
        u.setMdpAChanger(false);
        j.setUtiliseLe(horloge.instant());
        jetons.invaliderTous(u.getId(), horloge.instant());
        sessions.revoquerTous(u.getId());
        journal.tracerPour(u.getLogin(), "MOT_DE_PASSE_REINITIALISE_LIEN", "UTILISATEUR", u.getId(), null);
    }

    private Optional<JetonReinitialisation> jeton(String brut) {
        if (brut == null || brut.isBlank()) return Optional.empty();
        return jetons.findByJetonHash(ServiceAuth.hacher(brut.trim()))
                .filter(j -> j.getUtiliseLe() == null && j.getExpireLe().isAfter(horloge.instant()));
    }
}
