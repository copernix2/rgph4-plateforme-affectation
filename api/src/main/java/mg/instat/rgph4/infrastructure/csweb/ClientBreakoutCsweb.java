package mg.instat.rgph4.infrastructure.csweb;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import mg.instat.rgph4.application.dto.EtatBreakout;
import mg.instat.rgph4.application.dto.RelanceBreakout;
import mg.instat.rgph4.application.port.PasserelleBreakout;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Clock;
import java.time.Duration;
import java.util.*;

/**
 * Webhooks à jeton de CSWeb Community (pas de compte CSWeb ni d'OAuth) :
 *  - POST /breakout-webhook.php {"dictionary": …} : lance csweb:process-cases-by-dict et attend la fin (5 min au plus) ;
 *  - GET /breakout-status-webhook.php?dictionaries=… : cas collectés, traités, en attente, dernier et prochain passage.
 * Jeton commun BREAKOUT_WEBHOOK_TOKEN de CSWeb (CSWEB_WEBHOOK_JETON), ou un jeton par webhook depuis CSWeb 8.0.14 / 8.1.20.
 */
@Slf4j
@Component
public class ClientBreakoutCsweb implements PasserelleBreakout {

    private final boolean cswebActif;
    private final String jetonRelance;
    private final String jetonEtat;
    private final RestClient http;
    private final ObjectMapper json;
    private final Clock horloge;

    public ClientBreakoutCsweb(@Value("${csweb.actif:false}") boolean cswebActif,
                               @Value("${csweb.webhook.url:http://csweb-app}") String url,
                               @Value("${csweb.webhook.jeton:}") String jeton,
                               @Value("${csweb.webhook.jeton-breakout:}") String jetonBreakout,
                               @Value("${csweb.webhook.jeton-statut:}") String jetonStatut,
                               ObjectMapper json, Clock horloge) {
        this.cswebActif = cswebActif;
        this.jetonRelance = jetonBreakout == null || jetonBreakout.isBlank() ? jeton : jetonBreakout;
        this.jetonEtat = jetonStatut == null || jetonStatut.isBlank() ? jeton : jetonStatut;
        this.json = json; this.horloge = horloge;
        var client = java.net.http.HttpClient.newBuilder().version(java.net.http.HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(10)).build();
        var fabrique = new org.springframework.http.client.JdkClientHttpRequestFactory(client);
        fabrique.setReadTimeout(Duration.ofMinutes(6)); // le webhook attend la fin du passage (5 min au plus)
        this.http = RestClient.builder().baseUrl(url.replaceAll("/+$", "")).requestFactory(fabrique).build();
    }

    @Override public boolean actif() {
        return cswebActif && jetonRelance != null && !jetonRelance.isBlank() && jetonEtat != null && !jetonEtat.isBlank();
    }

    @Override public RelanceBreakout relancer(String dictionnaire, String motif) {
        var le = horloge.instant();
        try {
            JsonNode rep = http.post().uri("/breakout-webhook.php").header("Authorization", "Bearer " + jetonRelance)
                    .contentType(MediaType.APPLICATION_JSON).body(Map.of("dictionary", dictionnaire)).retrieve().body(JsonNode.class);
            return lireRelance(dictionnaire, le, motif, rep, null);
        } catch (RestClientResponseException e) {
            JsonNode rep = null;
            try { rep = json.readTree(e.getResponseBodyAsString()); } catch (Exception ignore) { /* corps non JSON */ }
            return lireRelance(dictionnaire, le, motif, rep, "HTTP " + e.getStatusCode().value());
        } catch (RuntimeException e) {
            return new RelanceBreakout(dictionnaire, le, motif, false, null, null, null, "CSWeb injoignable : " + e.getMessage());
        }
    }

    static RelanceBreakout lireRelance(String dictionnaire, java.time.Instant le, String motif, JsonNode rep, String statut) {
        if (rep == null || rep.isMissingNode()) return new RelanceBreakout(dictionnaire, le, motif, false, null, null, null,
                "réponse vide du webhook de breakout" + (statut == null ? "" : " (" + statut + ")"));
        JsonNode d = rep.path("data");
        Integer code = d.hasNonNull("exitCode") ? d.get("exitCode").asInt() : null;
        Long duree = d.hasNonNull("durationMs") ? d.get("durationMs").asLong() : null;
        String fichier = d.hasNonNull("logFile") ? d.get("logFile").asText() : null;
        boolean ok = rep.path("success").asBoolean(false) && (code == null || code == 0);
        String message = null;
        if (!ok) {
            String err = rep.path("error").path("message").asText("");
            String fin = fin(d.path("stderr").asText("")), sortie = fin(d.path("output").asText(""));
            message = (err.isBlank() ? (statut == null ? "échec" : statut) : err)
                    + (!fin.isBlank() ? " : " + fin : !sortie.isBlank() ? " : " + sortie : "");
        }
        return new RelanceBreakout(dictionnaire, le, motif, ok, code, duree, fichier, message);
    }

    /** Dernières lignes non vides d'une sortie de commande (là où CSWeb écrit la cause d'un échec). */
    private static String fin(String s) {
        List<String> l = s.lines().map(String::trim).filter(x -> !x.isEmpty()).toList();
        return String.join(" ", l.subList(Math.max(0, l.size() - 3), l.size()));
    }

    @Override public List<EtatBreakout> etats(Collection<String> dictionnaires) {
        List<EtatBreakout> r = new ArrayList<>();
        List<String> liste = List.copyOf(new LinkedHashSet<>(dictionnaires));
        for (int i = 0; i < liste.size(); i += 100) {
            String lot = String.join(",", liste.subList(i, Math.min(liste.size(), i + 100)));
            JsonNode rep;
            try {
                rep = http.get().uri(u -> u.path("/breakout-status-webhook.php").queryParam("dictionaries", lot).queryParam("limit", 100).build())
                        .header("Authorization", "Bearer " + jetonEtat).retrieve().body(JsonNode.class);
            } catch (RestClientResponseException e) {
                String msg = e.getResponseBodyAsString();
                try { msg = json.readTree(msg).path("error").path("message").asText(msg); } catch (Exception ignore) { /* corps non JSON */ }
                throw new IllegalStateException("HTTP " + e.getStatusCode().value() + " : " + msg);
            }
            if (rep == null || !rep.path("success").asBoolean(false)) throw new IllegalStateException("réponse du webhook d'état : "
                    + (rep == null ? "vide" : rep.path("error").path("message").asText("refus")));
            for (JsonNode d : rep.path("data")) r.add(lireEtat(d));
        }
        return r;
    }

    static EtatBreakout lireEtat(JsonNode d) {
        return new EtatBreakout(d.path("dictionary").asText(), d.path("breakout_configured").asBoolean(false),
                texte(d, "target_host") == null ? null : texte(d, "target_host") + (texte(d, "target_schema") == null ? "" : "/" + texte(d, "target_schema")),
                d.path("cron_enabled").asBoolean(false), texte(d, "cron_expression"), texte(d, "last_run"), texte(d, "next_run"),
                d.hasNonNull("last_exit_code") ? d.get("last_exit_code").asInt() : null, d.path("total_cases").asLong(0),
                d.hasNonNull("processed_cases") ? d.get("processed_cases").asLong() : null,
                d.hasNonNull("cases_pending") ? d.get("cases_pending").asLong() : null, texte(d, "last_processed_time"));
    }

    private static String texte(JsonNode d, String champ) { return d.hasNonNull(champ) ? d.get(champ).asText() : null; }
}
