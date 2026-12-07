package mg.instat.rgph4.domain.service.cspro;

import mg.instat.rgph4.infrastructure.cspro.LecteurDictionnaireCspro;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Cas écrits par la tablette (JSON CSPro 8) : ZD soumises, clôture de pré-ZD, et clôture conservée quand la plateforme réécrit REF_PREZD. */
class LectureCasTabletteTest {

    @Test
    void zd_soumise_avec_ilots_de_deux_pre_zd() {
        String cas = "{\"id\":{\"ZD_EQUIPE\":\"1001\",\"ZD_COMMUNE\":\"11105\",\"ZD_NUM\":\"002\"},"
                + "\"ZD_REC\":{\"ZD_UUID\":\"x\",\"ZD_NB_MEN\":180,\"ZD_STATUT\":2,\"ZD_VERSION\":3,\"ZD_PAR\":\"100100\",\"ZD_SUPPR\":0},"
                + "\"ZD_ILOTS\":[{\"ZDI_ILOT\":\"1110500100002\"},{\"ZDI_ILOT\":\"1110500400001\"}]}";
        var z = LectureCasTablette.zd(cas, false).orElseThrow();
        assertThat(z.equipe()).isEqualTo("1001");
        assertThat(z.commune()).isEqualTo("11105");
        assertThat(z.numero()).isEqualTo("002");
        assertThat(z.statut()).isEqualTo(2);
        assertThat(z.version()).isEqualTo(3);
        assertThat(z.menages()).isEqualTo(180);
        assertThat(z.ilots()).containsExactly("1110500100002", "1110500400001");
        assertThat(z.supprimee()).isFalse();
        assertThat(LectureCasTablette.zd(cas.replace("\"ZD_SUPPR\":0", "\"ZD_SUPPR\":1"), false).orElseThrow().supprimee()).isTrue();
        assertThat(LectureCasTablette.zd("ancien format texte", false)).isEmpty();
    }

    @Test
    void cloture_lue_dans_ref_prezd() {
        String cas = "{\"id\":{\"RP_EQUIPE\":\"1001\",\"RP_PREZD\":\"11105001\"},\"RP_REC\":{\"RP_STATUT\":1,\"RP_CLOTURE\":1,"
                + "\"RP_CLOT_DATE\":2612071430,\"RP_CLOT_PAR\":\"100100\",\"RP_CLOT_ILOTS\":37,\"RP_CLOT_UD\":412,\"RP_CLOT_MEN\":380}}";
        var c = LectureCasTablette.cloture(cas).orElseThrow();
        assertThat(c.cloturee()).isTrue();
        assertThat(c.preZd()).isEqualTo("11105001");
        assertThat(c.date()).isEqualTo("2612071430");
        assertThat(c.ilots()).isEqualTo(37);
        assertThat(c.unites()).isEqualTo(412);
        assertThat(c.menages()).isEqualTo(380);
    }

    @Test
    void la_plateforme_garde_la_cloture_du_chef_et_remplace_ses_fokontany() {
        DispositionCspro d = LecteurDictionnaireCspro.depuisRessource("REF_PREZD.dcf");
        DictionnairesCarto2027 dicos = new DictionnairesCarto2027(Map.of(d.nom(), d), Map.of());
        Set<String> plateforme = dicos.itemsPlateforme(DictionnairesCarto2027.REF_PREZD).orElseThrow();
        assertThat(plateforme).contains("RP_STATUT", "RP_DECOUP", "RP_FKT_CODE").doesNotContain("RP_CLOTURE", "RP_CLOT_MEN");
        String distant = "{\"id\":{\"RP_EQUIPE\":\"1001\",\"RP_PREZD\":\"11105001\"},\"RP_REC\":{\"RP_STATUT\":1,\"RP_DECOUP\":1,\"RP_CLOTURE\":1,\"RP_CLOT_MEN\":380},"
                + "\"RP_FKT\":[{\"RP_FKT_CODE\":\"001\"},{\"RP_FKT_CODE\":\"002\"}]}";
        String notre = "{\"id\":{\"RP_EQUIPE\":\"1001\",\"RP_PREZD\":\"11105001\"},\"RP_REC\":{\"RP_STATUT\":1,\"RP_DECOUP\":2,\"RP_DECOUP_V\":3},"
                + "\"RP_FKT\":[{\"RP_FKT_CODE\":\"001\"}]}";
        String fusion = d.fusionner(distant, notre, plateforme);
        assertThat(fusion).contains("\"RP_CLOTURE\":1", "\"RP_CLOT_MEN\":380", "\"RP_DECOUP\":2", "\"RP_DECOUP_V\":3").doesNotContain("\"002\"");
    }
}
