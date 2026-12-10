package mg.instat.rgph4.infrastructure.alertes;

import jakarta.mail.Message;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Envoi par un relais SMTP de type Brevo : expéditeur validé, nom affiché, identifiant SMTP jamais utilisé comme expéditeur. */
class EmetteurCourrielTest {

    /** Relais factice : construit de vrais messages MIME et les garde au lieu de les envoyer. */
    static class RelaisFactice extends JavaMailSenderImpl {
        final List<MimeMessage> envoyes = new ArrayList<>();
        @Override public void send(MimeMessage m) { envoyes.add(m); }
    }

    private static EmetteurCourriel emetteur(RelaisFactice relais, String hote, String expediteur, String identifiant) {
        var fabrique = new StaticListableBeanFactory();
        fabrique.addBean("relais", relais);
        return new EmetteurCourriel(fabrique.getBeanProvider(JavaMailSender.class), hote, expediteur, identifiant, "RGPH-4 Plateforme");
    }

    @Test void identifiantBrevoNEstPasUnExpediteur() {
        assertThat(EmetteurCourriel.choisirExpediteur("", "9a1b2c001@smtp-brevo.com")).isNull();
        assertThat(EmetteurCourriel.choisirExpediteur("rgph4.plateforme@gmail.com", "9a1b2c001@smtp-brevo.com")).isEqualTo("rgph4.plateforme@gmail.com");
        assertThat(EmetteurCourriel.choisirExpediteur(null, "alertes@instat.mg")).isEqualTo("alertes@instat.mg");
    }

    @Test void inactifSansHote() {
        assertThat(emetteur(new RelaisFactice(), "", "a@b.mg", "").actif()).isFalse();
        assertThat(emetteur(new RelaisFactice(), "smtp-relay.brevo.com", "a@b.mg", "").actif()).isTrue();
    }

    @Test void unDestinataireEnClairAvecNomExpediteur() throws Exception {
        var relais = new RelaisFactice();
        emetteur(relais, "smtp-relay.brevo.com", "rgph4.plateforme@gmail.com", "9a1b2c001@smtp-brevo.com")
                .envoyer("Réinitialisation du mot de passe", "Lien : https://exemple/reinitialiser?jeton=x", List.of("superviseur@instat.mg"));
        assertThat(relais.envoyes).hasSize(1);
        MimeMessage m = relais.envoyes.get(0);
        InternetAddress de = (InternetAddress) m.getFrom()[0];
        assertThat(de.getAddress()).isEqualTo("rgph4.plateforme@gmail.com");
        assertThat(de.getPersonal()).isEqualTo("RGPH-4 Plateforme");
        assertThat(m.getRecipients(Message.RecipientType.TO)).extracting(Object::toString).containsExactly("superviseur@instat.mg");
        assertThat(m.getSubject()).isEqualTo("Réinitialisation du mot de passe");
    }

    @Test void plusieursDestinatairesEnCopieCachee() throws Exception {
        var relais = new RelaisFactice();
        emetteur(relais, "smtp-relay.brevo.com", "rgph4.plateforme@gmail.com", "")
                .envoyer("[RGPH-4 plateforme] Alerte", "texte", List.of("a@instat.mg", "b@instat.mg", "pas-une-adresse", "a@instat.mg"));
        MimeMessage m = relais.envoyes.get(0);
        assertThat(m.getRecipients(Message.RecipientType.TO)).extracting(Object::toString).containsExactly("rgph4.plateforme@gmail.com");
        assertThat(m.getRecipients(Message.RecipientType.BCC)).extracting(Object::toString).containsExactly("a@instat.mg", "b@instat.mg");
    }

    @Test void sansExpediteurValableLEnvoiEchoueAvecLaConsigne() {
        var relais = new RelaisFactice();
        var e = emetteur(relais, "smtp-relay.brevo.com", "", "9a1b2c001@smtp-brevo.com");
        assertThatThrownBy(() -> e.envoyer("s", "t", List.of("a@instat.mg"))).hasMessageContaining("APP_ALERTES_EXPEDITEUR");
        assertThat(relais.envoyes).isEmpty();
    }
}
