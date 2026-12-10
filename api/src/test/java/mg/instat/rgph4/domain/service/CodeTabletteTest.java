package mg.instat.rgph4.domain.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CodeTabletteTest {

    @Test
    void ajoute_le_masque_chiffre_par_chiffre_sans_retenue() {
        assertThat(CodeTablette.reponse("4826")).isEqualTo("5147");
        assertThat(CodeTablette.reponse("9999")).isEqualTo("0210");
        assertThat(CodeTablette.reponse(" 00 00 ")).isEqualTo("1321");
    }

    @Test
    void refuse_un_code_qui_n_a_pas_quatre_chiffres() {
        assertThat(CodeTablette.valide("482")).isFalse();
        assertThat(CodeTablette.valide("48a6")).isFalse();
        assertThatThrownBy(() -> CodeTablette.reponse("48265")).isInstanceOf(IllegalArgumentException.class);
    }
}
