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

    @Test
    void bati_deplace_par_la_tablette_garde_sa_position() {
        DispositionCspro d = LecteurDictionnaireCspro.depuisRessource("BATI.dcf");
        DictionnairesCarto2027 dicos = new DictionnairesCarto2027(Map.of(d.nom(), d), Map.of());
        String notre = "{\"id\":{\"BT_EQUIPE\":\"1001\",\"BT_PREZD\":\"11105001\",\"BT_ILOT\":\"00100\",\"BT_NUM\":\"001\"},\"BT_REC\":{\"BT_LAT\":-18.9,\"BT_LON\":47.5,\"BT_SOURCE\":1}}";
        String intact = "{\"id\":{\"BT_EQUIPE\":\"1001\",\"BT_PREZD\":\"11105001\",\"BT_ILOT\":\"00100\",\"BT_NUM\":\"001\"},\"BT_REC\":{\"BT_LAT\":-18.8,\"BT_LON\":47.4,\"BT_SOURCE\":1}}";
        String deplace = "{\"id\":{\"BT_EQUIPE\":\"1001\",\"BT_PREZD\":\"11105001\",\"BT_ILOT\":\"00100\",\"BT_NUM\":\"001\"},\"BT_REC\":{\"BT_LAT\":-18.8,\"BT_LON\":47.4,\"BT_SOURCE\":1,\"BT_DEPLACE\":1,\"BT_DEPL_M\":35}}";
        assertThat(dicos.itemsPlateforme(DictionnairesCarto2027.BATI, intact).orElseThrow()).contains("BT_LAT", "BT_LON", "BT_SOURCE");
        assertThat(d.fusionner(intact, notre, dicos.itemsPlateforme(DictionnairesCarto2027.BATI, intact).orElseThrow())).contains("\"BT_LAT\":-18.9", "\"BT_LON\":47.5");
        assertThat(dicos.itemsPlateforme(DictionnairesCarto2027.BATI, deplace).orElseThrow()).containsExactly("BT_SOURCE");
        String fusion = d.fusionner(deplace, notre, dicos.itemsPlateforme(DictionnairesCarto2027.BATI, deplace).orElseThrow());
        assertThat(fusion).contains("\"BT_LAT\":-18.8", "\"BT_LON\":47.4", "\"BT_DEPLACE\":1", "\"BT_DEPL_M\":35", "\"BT_SOURCE\":1");
    }

    @Test
    void affect_garde_le_controle_saisi_sur_la_tablette() {
        DispositionCspro d = LecteurDictionnaireCspro.depuisRessource("AFFECT.dcf");
        DictionnairesCarto2027 dicos = new DictionnairesCarto2027(Map.of(d.nom(), d), Map.of());
        Set<String> plateforme = dicos.itemsPlateforme(DictionnairesCarto2027.AFFECT).orElseThrow();
        String rec = d.enregistrements().get(0).nom();
        assertThat(d.enregistrements().get(0).items().stream().map(DispositionCspro.Item::nom)).contains("AF_AGENT", "AF_CTRL");
        String distant = "{\"id\":{},\"" + rec + "\":{\"AF_AGENT\":\"100101\",\"AF_SOURCE\":2,\"AF_CTRL\":1,\"AF_CTRL_COM\":\"vu\"}}";
        String notre = "{\"id\":{},\"" + rec + "\":{\"AF_AGENT\":\"100102\",\"AF_SOURCE\":1}}";
        String fusion = d.fusionner(distant, notre, plateforme);
        assertThat(fusion).contains("\"AF_AGENT\":\"100102\"", "\"AF_SOURCE\":1", "\"AF_CTRL\":1", "\"AF_CTRL_COM\":\"vu\"");
    }

    @Test
    void com2_pre_rempli_sans_toucher_aux_lignes_du_chef() {
        DispositionCspro d = LecteurDictionnaireCspro.depuisRessource("CAHIER_COMMUNE.dcf");
        DictionnairesCarto2027 dicos = new DictionnairesCarto2027(Map.of(d.nom(), d), Map.of());
        Set<String> plateforme = dicos.itemsPlateforme(DictionnairesCarto2027.COMMUNE).orElseThrow();
        Map<String, String> cles = dicos.clesOccurrences(DictionnairesCarto2027.COMMUNE);
        String notre = "{\"id\":{},\"COM1\":{\"LCOM14\":\"Masindray\"},\"COM2\":[{\"COM22A\":1,\"COM22B\":\"Ambohibe\"},{\"COM22A\":2,\"COM22B\":\"Antsahabe\"}]}";
        // cas encore sans COM2 : les fokontany de la plateforme sont posés
        assertThat(d.fusionner("{\"id\":{},\"COM1\":{\"COM21\":2}}", notre, plateforme, cles))
                .contains("\"COM21\":2", "\"Ambohibe\"", "\"Antsahabe\"");
        // le chef a corrigé le nom du 1, complété COM22C et ajouté un fokontany 7 : tout est gardé, le 2 est ajouté
        String distant = "{\"id\":{},\"COM1\":{\"COM21\":3},\"COM2\":[{\"COM22A\":1,\"COM22B\":\"Ambohibe Nord\",\"COM22C\":1200},{\"COM22A\":7,\"COM22B\":\"Nouveau\"}]}";
        String fusion = d.fusionner(distant, notre, plateforme, cles);
        assertThat(fusion).contains("\"Ambohibe Nord\"", "\"COM22C\":1200", "\"Nouveau\"", "\"Antsahabe\"", "\"LCOM14\":\"Masindray\"")
                .doesNotContain("\"COM22B\":\"Ambohibe\"");
        assertThat(fusion.indexOf("Nouveau")).isLessThan(fusion.indexOf("Antsahabe"));
    }
}
