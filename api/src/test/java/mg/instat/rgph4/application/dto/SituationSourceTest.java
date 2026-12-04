package mg.instat.rgph4.application.dto;

import org.junit.jupiter.api.Test;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

class SituationSourceTest {

    @Test
    void vueAbsenteDerriereUnBadSqlGrammarGenerique() {
        SQLException cause = new SQLException("ERREUR: la relation « v_avancement_ilot » n'existe pas", "42P01");
        RuntimeException e = new RuntimeException("StatementCallback; bad SQL grammar [SELECT * FROM v_avancement_ilot]", cause);
        SituationSource s = SituationSource.depuis(e);
        assertThat(s.etat()).isEqualTo(SituationSource.Etat.VUE_ABSENTE);
        assertThat(s.message()).contains("v_avancement_ilot").doesNotContain("bad SQL grammar");
    }

    @Test
    void vueAbsenteParMessageSansSqlState() {
        SituationSource s = SituationSource.depuis(new RuntimeException("relation \"v_concessions\" does not exist"));
        assertThat(s.etat()).isEqualTo(SituationSource.Etat.VUE_ABSENTE);
    }

    @Test
    void panneQuandLaConnexionEchoue() {
        RuntimeException e = new RuntimeException("Failed to obtain JDBC Connection", new SQLException("Connection refused", "08001"));
        SituationSource s = SituationSource.depuis(e);
        assertThat(s.etat()).isEqualTo(SituationSource.Etat.PANNE);
        assertThat(s.message()).isEqualTo("Connection refused");
    }

    @Test
    void messageTronqueA200Caracteres() {
        SituationSource s = SituationSource.depuis(new RuntimeException("x".repeat(300)));
        assertThat(s.message()).hasSize(200);
    }
}
