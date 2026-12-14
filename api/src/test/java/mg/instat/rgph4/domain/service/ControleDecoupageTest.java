package mg.instat.rgph4.domain.service;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Découpage d'une commune en ZD : îlots en code complet, ZD à cheval sur deux pré-ZD admise. */
class ControleDecoupageTest {

    private static final Set<String> ATTENDUS = Set.of("1110500100001", "1110500100002", "1110500400001");

    @Test
    void zd_a_cheval_sur_deux_pre_zd_acceptee() {
        assertThat(ControleDecoupage.anomalies(ATTENDUS, List.of(
                new ControleDecoupage.ZdProposee("001", List.of("1110500100001")),
                new ControleDecoupage.ZdProposee("002", List.of("1110500100002", "1110500400001"))))).isEmpty();
    }

    @Test
    void oublis_doublons_et_inconnus_signales() {
        List<String> a = ControleDecoupage.anomalies(ATTENDUS, List.of(
                new ControleDecoupage.ZdProposee("001", List.of("1110500100001", "9999900100001")),
                new ControleDecoupage.ZdProposee("001", List.of("1110500100001"))));
        assertThat(a).anyMatch(x -> x.startsWith("Numéro de ZD en double"))
                .anyMatch(x -> x.contains("9999900100001"))
                .anyMatch(x -> x.startsWith("Îlots placés dans plusieurs ZD : 1110500100001"))
                .anyMatch(x -> x.equals("Îlots non placés dans une ZD : 1110500100002, 1110500400001"));
    }

    @Test
    void code_complet_d_un_ilot() {
        assertThat(NommageCsweb.codeIlot("11105_001", "00002")).isEqualTo("1110500100002");
        assertThat(NommageCsweb.numeroIlotTablette("001")).isEqualTo("00100");
        assertThat(NommageCsweb.numeroIlotTablette("012-3")).isEqualTo("01203");
    }
}
