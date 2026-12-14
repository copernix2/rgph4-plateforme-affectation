package mg.instat.rgph4.application.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import mg.instat.rgph4.domain.service.cspro.DictionnairesCarto2027;
import mg.instat.rgph4.domain.service.cspro.DispositionCspro;
import mg.instat.rgph4.infrastructure.cspro.LecteurDictionnaireCspro;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Refonte du 14/12/2026 : les limites des îlots et des pré-ZD voyagent dans les cas ILOT (IL_GEO) et REF_PREZD (RP_LIM). */
class LimitesDansLesCasTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void numeroIlot_LILOT3_plus_EXT2_commeLeMobile() {
        assertThat(GenerateurCasEquipe.ilot5("001")).isEqualTo("00100");
        assertThat(GenerateurCasEquipe.ilot5("1")).isEqualTo("00100");
        assertThat(GenerateurCasEquipe.ilot5("001-2")).isEqualTo("00102");
        assertThat(GenerateurCasEquipe.ilot5("027")).isEqualTo("02700");
        assertThat(GenerateurCasEquipe.ilot5("A12")).isEqualTo("A12");
    }

    @Test
    void lesDictionnairesEmbarquesPortentLesSommets() throws Exception {
        DispositionCspro ilot = LecteurDictionnaireCspro.depuisRessource("ILOT.dcf");
        assertThat(ilot.nom()).isEqualTo(DictionnairesCarto2027.ILOT);
        assertThat(ilot.enregistrement("IL_GEO").maximum()).isEqualTo(DictionnairesCarto2027.SOMMETS_MAX);
        assertThat(ilot.aItem("IL_GEO_SRC")).isTrue();
        DispositionCspro ref = LecteurDictionnaireCspro.depuisRessource("REF_PREZD.dcf");
        assertThat(ref.enregistrement("RP_LIM").maximum()).isEqualTo(DictionnairesCarto2027.SOMMETS_MAX);
    }

    @Test
    void unIlotValideOuRediteSurLaTabletteNestPlusTouche() {
        assertThat(DictionnairesCarto2027.ilotPrisEnMainParLaTablette("{\"IL_REC\":{\"IL_VALID\":1,\"IL_GEO_SRC\":1}}")).isTrue();
        assertThat(DictionnairesCarto2027.ilotPrisEnMainParLaTablette("{\"IL_REC\":{\"IL_VALID\":0,\"IL_GEO_SRC\":2}}")).isTrue();
        assertThat(DictionnairesCarto2027.ilotPrisEnMainParLaTablette("{\"IL_REC\":{\"IL_VALID\":0,\"IL_GEO_SRC\":1}}")).isFalse();
        assertThat(DictionnairesCarto2027.ilotPrisEnMainParLaTablette("{\"IL_REC\":{}}")).isFalse();
        assertThat(DictionnairesCarto2027.ilotPrisEnMainParLaTablette(null)).isFalse();
    }

    @Test
    void laFusionRemplaceLaLimiteEtGardeLeTravailDeLaTablette() throws Exception {
        DispositionCspro d = LecteurDictionnaireCspro.depuisRessource("ILOT.dcf");
        Map<String, Object> ids = Map.of("IL_EQUIPE", "1001", "IL_PREZD", "11614001", "IL_ILOT", "00027");
        String distant = d.cas(ids, List.of(
                new DispositionCspro.Ligne("IL_REC", Map.of("IL_UUID", "x", "IL_AGENT", "100101", "IL_VALID", 0, "IL_STATUT", 2, "IL_GEO_SRC", 1)),
                sommet(1, 1, "47.5", "-18.9"), sommet(1, 1, "47.6", "-18.9"), sommet(1, 1, "47.5", "-18.9")));
        List<DispositionCspro.Ligne> nouvelle = new ArrayList<>();
        nouvelle.add(new DispositionCspro.Ligne("IL_REC", Map.of("IL_UUID", "y", "IL_VALID", 0, "IL_STATUT", 0, "IL_GEO_SRC", 1)));
        for (String[] p : new String[][]{{"47.5", "-18.9"}, {"47.6", "-18.9"}, {"47.6", "-18.8"}, {"47.5", "-18.9"}}) nouvelle.add(sommet(1, 1, p[0], p[1]));
        String notre = d.cas(ids, nouvelle);
        DictionnairesCarto2027 dicos = new DictionnairesCarto2027(Map.of(DictionnairesCarto2027.ILOT, d), Map.of());
        JsonNode r = JSON.readTree(d.fusionner(distant, notre, dicos.itemsPlateforme(DictionnairesCarto2027.ILOT).orElseThrow()));
        assertThat(r.path("IL_GEO")).hasSize(4);
        assertThat(r.path("IL_REC").path("IL_AGENT").asText()).isEqualTo("100101");
        assertThat(r.path("IL_REC").path("IL_UUID").asText()).isEqualTo("x");
        assertThat(r.path("IL_REC").path("IL_STATUT").asInt()).isEqualTo(2); // statut de collecte de la tablette jamais écrasé
        assertThat(r.path("IL_GEO").get(2).path("ILG_LAT").decimalValue()).isEqualByComparingTo(new BigDecimal("-18.8"));
    }

    private static DispositionCspro.Ligne sommet(int poly, int anneau, String lon, String lat) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ILG_POLY", poly); m.put("ILG_ANNEAU", anneau); m.put("ILG_LON", lon); m.put("ILG_LAT", lat);
        return new DispositionCspro.Ligne("IL_GEO", m);
    }
}
