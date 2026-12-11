package mg.instat.rgph4.infrastructure.alertes;

import jakarta.mail.internet.InternetAddress;
import mg.instat.rgph4.application.port.EmetteurAlertes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Alerte par courriel via un relais SMTP (Brevo, Gmail, serveur INSTAT…) : serveur SMTP_HOTE, destinataires
 * APP_ALERTES_DESTINATAIRES ; inactif tant que SMTP_HOTE est vide.
 *
 * L'expéditeur est APP_ALERTES_EXPEDITEUR (adresse validée chez le fournisseur), à défaut l'identifiant SMTP s'il a la forme
 * d'une adresse d'expédition. Chez Brevo l'identifiant (xxx@smtp-brevo.com) n'est qu'un login : il est refusé comme
 * expéditeur, et l'envoi échoue avec un message qui dit quoi renseigner (consigné dans les alertes envoyées).
 */
@Component
public class EmetteurCourriel implements EmetteurAlertes {
    private static final Logger log = LoggerFactory.getLogger(EmetteurCourriel.class);

    private final ObjectProvider<JavaMailSender> envoi;
    private final boolean configure;
    private final String expediteur;
    private final String nom;

    public EmetteurCourriel(ObjectProvider<JavaMailSender> envoi, @Value("${spring.mail.host:}") String hote,
                            @Value("${app.alertes.expediteur:}") String expediteur, @Value("${spring.mail.username:}") String identifiant,
                            @Value("${app.alertes.expediteur-nom:RGPH-4 Plateforme}") String nom) {
        this.envoi = envoi;
        this.configure = hote != null && !hote.isBlank();
        this.expediteur = choisirExpediteur(expediteur, identifiant);
        this.nom = nom == null ? "" : nom.trim();
        if (configure && this.expediteur == null)
            log.warn("Courriel : SMTP_HOTE={} est renseigné mais aucun expéditeur valable ; renseignez APP_ALERTES_EXPEDITEUR (adresse validée chez le fournisseur)", hote);
    }

    /** Adresse d'expédition retenue, ou null : l'identifiant SMTP d'un relais (Brevo : …@smtp-brevo.com) n'en est pas une. */
    static String choisirExpediteur(String expediteur, String identifiant) {
        if (expediteur != null && expediteur.contains("@")) return expediteur.trim();
        if (identifiant != null && identifiant.contains("@") && !identifiant.toLowerCase().endsWith("smtp-brevo.com")) return identifiant.trim();
        return null;
    }

    String expediteur() { return expediteur; }

    @Override public String canal() { return "courriel"; }
    @Override public boolean actif() { return configure && envoi.getIfAvailable() != null; }

    @Override public void envoyer(String sujet, String texte, List<String> destinataires) {
        List<String> a = destinataires.stream().filter(d -> d != null && d.contains("@")).map(String::trim).distinct().toList();
        if (a.isEmpty()) return;
        if (expediteur == null) throw new IllegalStateException("aucun expéditeur : renseigner APP_ALERTES_EXPEDITEUR (adresse validée chez le fournisseur SMTP)");
        JavaMailSender s = envoi.getObject();
        try {
            var m = s.createMimeMessage();
            var h = new MimeMessageHelper(m, false, "UTF-8");
            h.setFrom(nom.isEmpty() ? new InternetAddress(expediteur) : new InternetAddress(expediteur, nom, "UTF-8"));
            // Plusieurs destinataires : copie cachée, pour que chacun ne voie pas les adresses des autres
            if (a.size() == 1) h.setTo(a.get(0));
            else { h.setTo(expediteur); h.setBcc(a.toArray(String[]::new)); }
            h.setSubject(sujet);
            h.setText(texte, false);
            s.send(m);
        } catch (jakarta.mail.MessagingException | java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException("courriel mal formé : " + e.getMessage(), e);
        }
    }
}
