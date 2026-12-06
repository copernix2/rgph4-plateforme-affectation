package mg.instat.rgph4.domain.service.cspro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import mg.instat.rgph4.infrastructure.cspro.LecteurDictionnaireCspro;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Les cas écrits suivent le format JSON que CSEntry 8 échange avec CSWeb (constat du 06/12/2026) : "id" + un objet par enregistrement
 * (tableau si le dictionnaire en admet plusieurs), nombres pour les numériques, chaînes sans espaces de fin, items à blanc absents ;
 * la clé reste à largeur fixe et jamais tronquée.
 */
class DispositionCsproTest {

    static final ObjectMapper JSON = new ObjectMapper();
    DispositionCspro refPrezd = LecteurDictionnaireCspro.depuisRessource("REF_PREZD.dcf");
    DispositionCspro bati = LecteurDictionnaireCspro.depuisRessource("BATI.dcf");

    static JsonNode lire(String texte) { try { return JSON.readTree(texte); } catch (Exception e) { throw new AssertionError(e); } }

    @Test
    void cleEtJsonDunCasRefPrezd() {
        Map<String, Object> ids = Map.of("RP_EQUIPE", "0001", "RP_PREZD", "11105001");
        assertThat(refPrezd.cle(ids)).isEqualTo("000111105001");
        String texte = refPrezd.cas(ids, List.of(
                new DispositionCspro.Ligne("RP_REC", Map.of("RP_PROV", "1", "RP_REG", "11", "RP_REG_L", "Analamanga  ", "RP_COM", "11105", "RP_MILIEU", 1, "RP_MEN_EST", 250, "RP_VERSION", "3")),
                new DispositionCspro.Ligne("RP_FKT", Map.of("RP_FKT_CODE", "001", "RP_FKT_NOM", "Ambohimanga"))));
        assertThat(texte).doesNotContain("\n").startsWith("{\"id\":{\"RP_EQUIPE\":\"0001\",\"RP_PREZD\":\"11105001\"},\"RP_REC\":{");
        JsonNode j = lire(texte);
        assertThat(j.get("RP_REC").get("RP_PROV").asInt()).isEqualTo(1);
        assertThat(j.get("RP_REC").get("RP_REG").asInt()).isEqualTo(11);
        assertThat(j.get("RP_REC").get("RP_REG_L").asText()).isEqualTo("Analamanga");
        assertThat(j.get("RP_REC").get("RP_MEN_EST").asInt()).isEqualTo(250);
        assertThat(j.get("RP_REC").get("RP_VERSION").asText()).isEqualTo("3");
        assertThat(j.get("RP_REC").has("RP_DIST")).as("item à blanc absent").isFalse();
        assertThat(j.get("RP_FKT").isArray()).as("RP_FKT admet 99 occurrences : tableau").isTrue();
        assertThat(j.get("RP_FKT").get(0).get("RP_FKT_CODE").asText()).isEqualTo("001");
        assertThat(j.has("RP_LOC")).isFalse();
        assertThat(j.get("RP_REC").isObject()).as("RP_REC unique : objet").isTrue();
    }

    @Test
    void identifiantTropLongRefuseMaisItemAlphaTronque() {
        assertThatThrownBy(() -> refPrezd.cle(Map.of("RP_EQUIPE", "00001", "RP_PREZD", "11105001")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("RP_EQUIPE");
        assertThatThrownBy(() -> refPrezd.cas(Map.of("RP_EQUIPE", "00001", "RP_PREZD", "11105001"), List.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("RP_EQUIPE");
        String texte = refPrezd.cas(Map.of("RP_EQUIPE", "0001", "RP_PREZD", "11105001"),
                List.of(new DispositionCspro.Ligne("RP_REC", Map.of("RP_REG_L", "x".repeat(80), "RP_MEN_EST", 12345))));
        assertThat(lire(texte).get("RP_REC").get("RP_REG_L").asText()).isEqualTo("x".repeat(60));
        assertThatThrownBy(() -> refPrezd.cas(Map.of("RP_EQUIPE", "0001", "RP_PREZD", "11105001"),
                List.of(new DispositionCspro.Ligne("RP_REC", Map.of("RP_MEN_EST", 1234567))))).hasMessageContaining("RP_MEN_EST");
    }

    @Test
    void decimalesEtRemplacement() {
        Map<String, Object> ids = Map.of("BT_EQUIPE", "0001", "BT_PREZD", "11105001", "BT_ILOT", "00027", "BT_NUM", "002");
        String texte = bati.cas(ids, List.of(new DispositionCspro.Ligne("BT_REC", Map.of("BT_LAT", -18.91234567, "BT_LON", 47.5, "BT_SOURCE", 1))));
        assertThat(texte).isEqualTo("{\"id\":{\"BT_EQUIPE\":\"0001\",\"BT_PREZD\":\"11105001\",\"BT_ILOT\":\"00027\",\"BT_NUM\":\"002\"},"
                + "\"BT_REC\":{\"BT_LAT\":-18.9123457,\"BT_LON\":47.5000000,\"BT_SOURCE\":1}}");
        String avant = refPrezd.cas(Map.of("RP_EQUIPE", "0001", "RP_PREZD", "11105001"),
                List.of(new DispositionCspro.Ligne("RP_REC", Map.of("RP_MILIEU", 1)), new DispositionCspro.Ligne("RP_FKT", Map.of("RP_FKT_CODE", "001"))));
        String modifie = refPrezd.remplacer(avant, "RP_MILIEU", 2);
        assertThat(lire(modifie).get("RP_REC").get("RP_MILIEU").asInt()).isEqualTo(2);
        assertThat(lire(modifie).get("RP_FKT")).isEqualTo(lire(avant).get("RP_FKT"));
        assertThat(refPrezd.remplacer(avant, "RP_STATUT", 9)).contains("\"RP_STATUT\":9");
        assertThat(lire(refPrezd.remplacer(avant, "RP_MILIEU", "")).get("RP_REC").has("RP_MILIEU")).isFalse();
        assertThatThrownBy(() -> refPrezd.remplacer(avant, "RP_ABSENT", 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> refPrezd.remplacer("1000111105001 texte 7.x", "RP_MILIEU", 1)).isInstanceOf(IllegalArgumentException.class);
        assertThat(DispositionCspro.estJson(avant)).isTrue();
        assertThat(DispositionCspro.estJson("1000111105001")).isFalse();
    }

    @Test
    void tropDoccurrencesRefuse() {
        List<DispositionCspro.Ligne> lignes = new java.util.ArrayList<>();
        for (int i = 0; i < 100; i++) lignes.add(new DispositionCspro.Ligne("RP_FKT", Map.of("RP_FKT_CODE", String.format("%03d", i))));
        assertThatThrownBy(() -> refPrezd.cas(Map.of("RP_EQUIPE", "0001", "RP_PREZD", "11105001"), lignes))
                .hasMessageContaining("RP_FKT");
        assertThatThrownBy(() -> refPrezd.cas(Map.of("RP_EQUIPE", "0001", "RP_PREZD", "11105001"),
                List.of(new DispositionCspro.Ligne("RP_REC", Map.of()), new DispositionCspro.Ligne("RP_REC", Map.of())))).hasMessageContaining("RP_REC");
    }

    /** Contrat du .dcf final de CARTO2027 : RP_STATUT, RP_DECOUP, RP_DECOUP_V, RP_DECOUP_COM existent et s'écrivent comme items de RP_REC. */
    @Test
    void statutEtDecoupage() {
        JsonNode j = lire(refPrezd.cas(Map.of("RP_EQUIPE", "0001", "RP_PREZD", "11105001"),
                List.of(new DispositionCspro.Ligne("RP_REC", Map.of("RP_STATUT", 1, "RP_DECOUP", 3, "RP_DECOUP_V", 2, "RP_DECOUP_COM", "Limite nord fausse")))));
        assertThat(j.get("RP_REC").get("RP_STATUT").asInt()).isEqualTo(1);
        assertThat(j.get("RP_REC").get("RP_DECOUP").asInt()).isEqualTo(3);
        assertThat(j.get("RP_REC").get("RP_DECOUP_V").asInt()).isEqualTo(2);
        assertThat(j.get("RP_REC").get("RP_DECOUP_COM").asText()).isEqualTo("Limite nord fausse");
    }

    @Test
    void fusionNeReecritQueLesItemsDeLaPlateforme() {
        // REF_PREZD : la plateforme ne « possède » ici que RP_STATUT et RP_VERSION ; le reste de RP_REC et les RP_FKT du distant restent
        String notre = refPrezd.cas(Map.of("RP_EQUIPE", "0001", "RP_PREZD", "11105001"),
                List.of(new DispositionCspro.Ligne("RP_REC", Map.of("RP_VERSION", "7", "RP_STATUT", 9, "RP_PROV", 2))));
        String distant = "{\"id\":{\"RP_EQUIPE\":\"0001\",\"RP_PREZD\":\"11105001\"},\"RP_REC\":{\"RP_PROV\":5,\"RP_VERSION\":\"v1\",\"RP_STATUT\":1,\"RP_MILIEU\":2},\"RP_FKT\":[{\"RP_FKT_CODE\":\"001\",\"RP_FKT_NOM\":\"FKT\"}]}";
        JsonNode f = lire(refPrezd.fusionner(distant, notre, java.util.Set.of("RP_VERSION", "RP_STATUT")));
        assertThat(f.get("RP_REC").get("RP_PROV").asInt()).as("RP_PROV du distant conservé, pas le 2 de la plateforme").isEqualTo(5);
        assertThat(f.get("RP_REC").get("RP_MILIEU").asInt()).isEqualTo(2);
        assertThat(f.get("RP_REC").get("RP_VERSION").asText()).isEqualTo("7");
        assertThat(f.get("RP_REC").get("RP_STATUT").asInt()).isEqualTo(9);
        assertThat(f.get("RP_FKT").size()).isEqualTo(1);
        assertThat(refPrezd.fusionner("", notre, java.util.Set.of("RP_STATUT"))).isEqualTo(notre);
        assertThat(refPrezd.fusionner("1000111105001 ancien texte", notre, java.util.Set.of("RP_STATUT"))).as("ancien format texte remplacé").isEqualTo(notre);
        JsonNode sansRec = lire(refPrezd.fusionner("{\"id\":{},\"RP_FKT\":[{\"RP_FKT_CODE\":\"001\"}]}", notre, java.util.Set.of("RP_STATUT")));
        assertThat(sansRec.get("RP_REC").get("RP_STATUT").asInt()).isEqualTo(9);
        assertThat(sansRec.get("RP_FKT").size()).isEqualTo(1);
        assertThatThrownBy(() -> refPrezd.fusionner("", notre, java.util.Set.of("ABSENT"))).isInstanceOf(IllegalArgumentException.class);
    }
}
