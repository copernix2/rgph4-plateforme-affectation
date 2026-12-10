package mg.instat.rgph4.domain.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ClasseUniteTest {

    @Test
    void batimentClasseParSaFormeAutresParType() {
        assertThat(ClasseUnite.de(1, 2)).isEqualTo("B2");
        assertThat(ClasseUnite.de(1, null)).isEqualTo("B0");
        assertThat(ClasseUnite.de(1, 9)).isEqualTo("B0");
        assertThat(ClasseUnite.de(4, 2)).isEqualTo("T4");
        assertThat(ClasseUnite.de(5, null)).isEqualTo("T5");
        assertThat(ClasseUnite.de(7, null)).isEqualTo("T0");
        assertThat(ClasseUnite.libelle("B1")).isEqualTo("Bâtiment en matériaux précaires");
        assertThat(ClasseUnite.rang("B1")).isLessThan(ClasseUnite.rang("T4"));
    }
}
