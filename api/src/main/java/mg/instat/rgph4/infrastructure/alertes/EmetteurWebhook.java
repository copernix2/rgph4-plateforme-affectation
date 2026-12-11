package mg.instat.rgph4.infrastructure.alertes;

import mg.instat.rgph4.application.port.EmetteurAlertes;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

/**
 * Alerte envoyée en JSON à une adresse de webhook (APP_ALERTES_WEBHOOK) : messagerie d'équipe (Slack, Teams, Discord, Mattermost),
 * n8n ou passerelle WhatsApp. Le corps porte « text » (format commun aux messageries) ainsi que « sujet » et « texte ».
 */
@Component
public class EmetteurWebhook implements EmetteurAlertes {
    private final String url;
    private final RestClient client = RestClient.create();

    public EmetteurWebhook(@Value("${app.alertes.webhook:}") String url) { this.url = url == null ? "" : url.trim(); }

    @Override public String canal() { return "webhook"; }
    @Override public boolean actif() { return !url.isEmpty(); }
    @Override public void envoyer(String sujet, String texte, List<String> destinataires) {
        client.post().uri(url).body(Map.of("text", sujet + "\n" + texte, "sujet", sujet, "texte", texte)).retrieve().toBodilessEntity();
    }
}
