package mg.instat.rgph4.infrastructure.csweb;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/** Lecture des réponses des webhooks de CSWeb Community (formats de breakout-webhook.php et breakout-status-webhook.php). */
class ClientBreakoutCswebTest {

    final ObjectMapper json = new ObjectMapper();

    @Test
    void relance_reussie_et_en_echec() throws Exception {
        var ok = ClientBreakoutCsweb.lireRelance("UD_DICT", Instant.EPOCH, "m", json.readTree("""
                {"success":true,"data":{"dictionary":"UD_DICT","exitCode":0,"durationMs":4210,"logFile":"UD_DICT_20261210_103000-api.log","output":"ok"},"error":null}"""), null);
        assertThat(ok.ok()).isTrue();
        assertThat(ok.dureeMs()).isEqualTo(4210L);
        assertThat(ok.journal()).isEqualTo("UD_DICT_20261210_103000-api.log");

        var ko = ClientBreakoutCsweb.lireRelance("UD_DICT", Instant.EPOCH, "m", json.readTree("""
                {"success":false,"data":{"dictionary":"UD_DICT","exitCode":255,"output":"a\\nb\\nBreakout of UD_DICT stopped. dropping table failed","stderr":""},
                 "error":{"code":"breakout_failed","message":"Breakout exited with non-zero code (255)."}}"""), "HTTP 500");
        assertThat(ko.ok()).isFalse();
        assertThat(ko.codeSortie()).isEqualTo(255);
        assertThat(ko.message()).contains("non-zero code (255)").contains("dropping table failed");

        assertThat(ClientBreakoutCsweb.lireRelance("UD_DICT", Instant.EPOCH, "m", null, "HTTP 502").message()).contains("HTTP 502");
    }

    @Test
    void etat_configure_et_non_configure() throws Exception {
        var e = ClientBreakoutCsweb.lireEtat(json.readTree("""
                {"dictionary":"UD_DICT","breakout_configured":true,"target_host":"postgres:5432","target_schema":"csweb_analytics","cron_enabled":true,
                 "cron_expression":"*/15 * * * *","last_run":"2026-12-10 10:00:00","next_run":"2026-12-10 10:15:00","last_exit_code":0,
                 "total_cases":250,"processed_cases":248,"cases_pending":2,"last_processed_time":"2026-12-10 09:59:45"}"""));
        assertThat(e.configure()).isTrue();
        assertThat(e.baseCible()).isEqualTo("postgres:5432/csweb_analytics");
        assertThat(e.casEnAttente()).isEqualTo(2L);
        assertThat(e.dernierCode()).isZero();

        var n = ClientBreakoutCsweb.lireEtat(json.readTree("""
                {"dictionary":"LOC_DICT","breakout_configured":false,"target_host":null,"cron_enabled":false,"last_exit_code":null,
                 "total_cases":12,"processed_cases":null,"cases_pending":null}"""));
        assertThat(n.configure()).isFalse();
        assertThat(n.baseCible()).isNull();
        assertThat(n.casEnAttente()).isNull();
        assertThat(n.dernierCode()).isNull();
    }
}
