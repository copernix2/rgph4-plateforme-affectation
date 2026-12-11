package mg.instat.rgph4.domain.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Login ZXXXYY : Z phase, XXX numéro d'équipe, YY agent (00 = chef). */
class IdentifiantsTabletteTest {

    @Test
    void loginDuChefEtDesAgents() {
        assertThat(IdentifiantsTablette.login(1, "EQ-7", "00")).isEqualTo("100700");
        assertThat(IdentifiantsTablette.login(0, "012", "03")).isEqualTo("001203");
        assertThat(IdentifiantsTablette.numeroAgent("100703")).isEqualTo("03");
        assertThat(IdentifiantsTablette.numeroAgent("chef1.demo")).isNull();
        assertThat(IdentifiantsTablette.estLoginTablette("100700", 1, "EQ-7")).isTrue();
        assertThat(IdentifiantsTablette.estLoginTablette("200700", 1, "EQ-7")).isFalse();
    }

    @Test
    void codesInvalidesRefuses() {
        assertThatThrownBy(() -> IdentifiantsTablette.numeroEquipe("EQ-1234")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> IdentifiantsTablette.numeroEquipe("EQ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> IdentifiantsTablette.login(1, "EQ-7", "7")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> IdentifiantsTablette.login(12, "EQ-7", "00")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void motDePasseNumeriqueAQuatreChiffres() {
        for (int i = 0; i < 20; i++) assertThat(IdentifiantsTablette.motDePasse()).matches("[0-9]{4}");
    }
}
