package mg.instat.rgph4.domain.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CodesSigTest {

    @Test
    void codePreZd_convertitLeCodeDuLabo() {
        assertThat(CodesSig.codePreZd("11614002")).isEqualTo("11614_002");
        assertThat(CodesSig.codePreZd(" 11105004 ")).isEqualTo("11105_004");
        assertThat(CodesSig.codePreZd("11614_002")).isEqualTo("11614_002");
        assertThatThrownBy(() -> CodesSig.codePreZd("12")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void numeroIlot_surTroisChiffresAvecExtension() {
        assertThat(CodesSig.numeroIlot("29", "00")).isEqualTo("029");
        assertThat(CodesSig.numeroIlot("029", "01")).isEqualTo("029-01");
        assertThat(CodesSig.numeroIlot("7", null)).isEqualTo("007");
        assertThat(CodesSig.numeroIlot("A1", "")).isEqualTo("A1");
    }

    @Test
    void milieuEtLibelle() {
        assertThat(CodesSig.milieu("1")).isEqualTo("URBAIN");
        assertThat(CodesSig.milieu("2")).isEqualTo("RURAL");
        assertThat(CodesSig.milieu("")).isNull();
        assertThat(CodesSig.milieu("urbain")).isEqualTo("URBAIN");
        assertThat(CodesSig.libelle("ANTANANARIVO AVARADRANO")).isEqualTo("Antananarivo Avaradrano");
        assertThat(CodesSig.libelle("5E ARRONDISSEMENT")).isEqualTo("5e Arrondissement");
        assertThat(CodesSig.libelle("AMBOHITR'ANDRIANA-SUD")).isEqualTo("Ambohitr'Andriana-Sud");
    }
}
