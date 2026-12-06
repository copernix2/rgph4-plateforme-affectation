package mg.instat.rgph4.domain.service.cspro;

import mg.instat.rgph4.infrastructure.cspro.LecteurDictionnaireCspro;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Les cas écrits suivent le .dcf embarqué : largeur fixe, zéros à gauche, décimales avec le point, jamais d'identifiant tronqué. */
class DispositionCsproTest {

    DispositionCspro refPrezd = LecteurDictionnaireCspro.depuisRessource("REF_PREZD.dcf");
    DispositionCspro bati = LecteurDictionnaireCspro.depuisRessource("BATI.dcf");

    @Test
    void cleEtLignesDunCasRefPrezd() {
        Map<String, Object> ids = Map.of("RP_PHASE", "0", "RP_EQUIPE", "001", "RP_PREZD", "11105001");
        assertThat(refPrezd.cle(ids)).isEqualTo("000111105001");
        String texte = refPrezd.cas(ids, List.of(
                new DispositionCspro.Ligne("RP_REC", Map.of("RP_PROV", "1", "RP_REG", "11", "RP_REG_L", "Analamanga", "RP_COM", "11105", "RP_MILIEU", 1, "RP_MEN_EST", 250, "RP_VERSION", "3")),
                new DispositionCspro.Ligne("RP_FKT", Map.of("RP_FKT_CODE", "001", "RP_FKT_NOM", "Ambohimanga"))));
        String[] lignes = texte.split("\n");
        assertThat(lignes).hasSize(2);
        int largeurRec = 1 + 12 + refPrezd.enregistrement("RP_REC").items().stream().mapToInt(DispositionCspro.Item::longueur).sum();
        assertThat(lignes[0]).hasSize(largeurRec).startsWith("1000111105001" + "1" + "11" + String.format("%-60s", "Analamanga"));
        assertThat(lignes[0]).contains("00250"); // RP_MEN_EST sur 5 avec zéros à gauche
        assertThat(lignes[1]).startsWith("2000111105001001" + String.format("%-60s", "Ambohimanga"));
    }

    @Test
    void identifiantTropLongRefuseMaisItemAlphaTronque() {
        assertThatThrownBy(() -> refPrezd.cle(Map.of("RP_PHASE", "0", "RP_EQUIPE", "0001", "RP_PREZD", "11105001")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("RP_EQUIPE");
        String texte = refPrezd.cas(Map.of("RP_PHASE", "0", "RP_EQUIPE", "001", "RP_PREZD", "11105001"),
                List.of(new DispositionCspro.Ligne("RP_REC", Map.of("RP_REG_L", "x".repeat(80)))));
        assertThat(texte).contains("x".repeat(60)).doesNotContain("x".repeat(61));
    }

    @Test
    void decimalesEtRemplacement() {
        Map<String, Object> ids = Map.of("BT_PHASE", "0", "BT_EQUIPE", "001", "BT_PREZD", "11105001", "BT_ILOT", "00027", "BT_NUM", "002");
        String texte = bati.cas(ids, List.of(new DispositionCspro.Ligne("BT_REC", Map.of("BT_LAT", -18.91234567, "BT_LON", 47.5, "BT_SOURCE", 1))));
        assertThat(texte).isEqualTo("1" + "000111105001" + "00027" + "002" + " -18.9123457" + "  47.5000000" + "1");
        String modifie = refPrezd.remplacer(refPrezd.cas(Map.of("RP_PHASE", "0", "RP_EQUIPE", "001", "RP_PREZD", "11105001"),
                List.of(new DispositionCspro.Ligne("RP_REC", Map.of("RP_MILIEU", 1)), new DispositionCspro.Ligne("RP_FKT", Map.of("RP_FKT_CODE", "001")))), "RP_MILIEU", 2);
        assertThat(modifie.split("\n")[0]).contains("2").doesNotContain("1" + "000111105001" + " " + "  " + " ".repeat(60) + "   " + " ".repeat(60) + "     " + " ".repeat(60) + " ".repeat(60) + "1");
        assertThat(modifie.split("\n")[1]).startsWith("2000111105001001");
        assertThatThrownBy(() -> refPrezd.remplacer("x", "RP_ABSENT", 1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void tropDoccurrencesRefuse() {
        List<DispositionCspro.Ligne> lignes = new java.util.ArrayList<>();
        for (int i = 0; i < 100; i++) lignes.add(new DispositionCspro.Ligne("RP_FKT", Map.of("RP_FKT_CODE", String.format("%03d", i))));
        assertThatThrownBy(() -> refPrezd.cas(Map.of("RP_PHASE", "0", "RP_EQUIPE", "001", "RP_PREZD", "11105001"), lignes))
                .hasMessageContaining("RP_FKT");
    }

    /** Contrat du .dcf final de CARTO2027 (05/12) : RP_STATUT en 301, RP_DECOUP 302, RP_DECOUP_V 303-304, RP_DECOUP_COM 305-424. */
    @Test
    void statutEtDecoupageAuxPositionsFinales() {
        String ligne = refPrezd.cas(Map.of("RP_PHASE", "0", "RP_EQUIPE", "001", "RP_PREZD", "11105001"),
                List.of(new DispositionCspro.Ligne("RP_REC", Map.of("RP_STATUT", 1, "RP_DECOUP", 3, "RP_DECOUP_V", 2, "RP_DECOUP_COM", "Limite nord fausse")))).split("\n")[0];
        assertThat(ligne).hasSize(424);
        assertThat(ligne.charAt(300)).isEqualTo('1');
        assertThat(ligne.charAt(301)).isEqualTo('3');
        assertThat(ligne.substring(302, 304)).isEqualTo("02");
        assertThat(ligne.substring(304)).startsWith("Limite nord fausse");
    }

    @Test
    void fusionNeReecritQueLesItemsDeLaPlateforme() {
        // REF_PREZD : la plateforme ne « possède » ici que RP_STATUT (301) et RP_VERSION (281-300) ; le reste de RP_REC et les RP_FKT restent
        String cle = "000111105001";
        String notre = refPrezd.cas(Map.of("RP_PHASE", "0", "RP_EQUIPE", "001", "RP_PREZD", "11105001"),
                List.of(new DispositionCspro.Ligne("RP_REC", Map.of("RP_VERSION", "7", "RP_STATUT", 9, "RP_PROV", 2))));
        String distant = ("1" + cle + "A" + " ".repeat(266) + "v1" + " ".repeat(18) + "1" + " ".repeat(123)) + "\n2" + cle + "001FKT";
        String fusion = refPrezd.fusionner(distant, notre, java.util.Set.of("RP_VERSION", "RP_STATUT"));
        String[] l = fusion.split("\n");
        assertThat(l).hasSize(2);
        assertThat(l[0].charAt(13)).isEqualTo('A'); // RP_PROV du distant conservé, pas le 2 de la plateforme
        assertThat(l[0].substring(280, 300)).isEqualTo(String.format("%-20s", "7"));
        assertThat(l[0].charAt(300)).isEqualTo('9');
        assertThat(l[0]).hasSize(424);
        assertThat(l[1]).isEqualTo("2" + cle + "001FKT");
        assertThat(refPrezd.fusionner("", notre, java.util.Set.of("RP_STATUT"))).isEqualTo(notre);
        assertThat(refPrezd.fusionner("2" + cle + "001FKT", notre, java.util.Set.of("RP_STATUT"))).isEqualTo(notre + "\n2" + cle + "001FKT");
        assertThatThrownBy(() -> refPrezd.fusionner("", notre, java.util.Set.of("ABSENT"))).isInstanceOf(IllegalArgumentException.class);
    }
}
