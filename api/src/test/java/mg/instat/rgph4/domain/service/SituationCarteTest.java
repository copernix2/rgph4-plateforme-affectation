package mg.instat.rgph4.domain.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SituationCarteTest {

    @Test
    void situationDeduiteDesPreZd() {
        assertThat(SituationCarte.de(0, 0, 0, 0, 0)).isEqualTo(SituationCarte.SANS_DECOUPAGE);
        assertThat(SituationCarte.de(5, 0, 0, 0, 0)).isEqualTo(SituationCarte.NON_AFFECTEE);
        assertThat(SituationCarte.de(5, 3, 0, 0, 0)).isEqualTo(SituationCarte.AFFECTEE);
        assertThat(SituationCarte.de(5, 3, 0, 2, 0)).isEqualTo(SituationCarte.EN_COURS);
        assertThat(SituationCarte.de(5, 3, 0, 0, 40)).isEqualTo(SituationCarte.EN_COURS);
        assertThat(SituationCarte.de(5, 5, 1, 0, 0)).isEqualTo(SituationCarte.EN_COURS);
        assertThat(SituationCarte.de(5, 5, 5, 0, 0)).isEqualTo(SituationCarte.TERMINEE);
    }

    @Test
    void tauxArrondiAuDixieme() {
        assertThat(SituationCarte.taux(3, 1, 10, 0)).isEqualTo(33.3);
        assertThat(SituationCarte.taux(0, 0, 4, 1)).isEqualTo(25.0);
        assertThat(SituationCarte.taux(0, 0, 0, 0)).isZero();
    }
}
