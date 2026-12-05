package mg.instat.rgph4.infrastructure.alertes;

import mg.instat.rgph4.application.port.EmetteurAlertes;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import java.util.List;

/** Alerte par courriel (serveur SMTP_HOTE, destinataires APP_ALERTES_DESTINATAIRES) ; inactif tant que SMTP n'est pas configuré. */
@Component
public class EmetteurCourriel implements EmetteurAlertes {
    private final ObjectProvider<JavaMailSender> envoi;
    private final String expediteur;
    private final boolean configure;

    public EmetteurCourriel(ObjectProvider<JavaMailSender> envoi, @Value("${spring.mail.host:}") String hote, @Value("${app.alertes.expediteur:}") String expediteur) {
        this.envoi = envoi; this.configure = hote != null && !hote.isBlank(); this.expediteur = expediteur;
    }

    @Override public String canal() { return "courriel"; }
    @Override public boolean actif() { return configure && envoi.getIfAvailable() != null; }
    @Override public void envoyer(String sujet, String texte, List<String> destinataires) {
        List<String> a = destinataires.stream().filter(d -> d.contains("@")).toList();
        if (a.isEmpty()) return;
        SimpleMailMessage m = new SimpleMailMessage();
        m.setTo(a.toArray(String[]::new));
        if (expediteur != null && !expediteur.isBlank()) m.setFrom(expediteur);
        m.setSubject(sujet);
        m.setText(texte);
        envoi.getObject().send(m);
    }
}
