package mg.instat.rgph4.infrastructure.reporting;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RequetesBreakoutCarto2027Test {

    @Test
    void les_requetes_lisent_les_tables_du_breakout_et_aucune_vue() {
        for (String r : new String[]{RequetesBreakoutCarto2027.AVANCEMENT_ILOT, RequetesBreakoutCarto2027.AVANCEMENT_JOUR, RequetesBreakoutCarto2027.CONCESSIONS}) {
            assertThat(r).startsWith("WITH unites AS (").contains("public.\"ud_level-1\" u").doesNotContain("v_");
        }
        assertThat(RequetesBreakoutCarto2027.CONCESSIONS).contains("public.\"loc_level-1\" l").contains("v.pre_zd_code = ?");
        assertThat(RequetesBreakoutCarto2027.AVANCEMENT_ILOT).doesNotContain("loc_level-1");
    }

    @Test
    void conversion_du_texte_cspro() {
        assertThat(RequetesBreakoutCarto2027.num("p.p02")).isEqualTo("(CASE WHEN p.p02 ~ '^\\s*-?[0-9]+([.,][0-9]+)?\\s*$' THEN replace(trim(p.p02), ',', '.')::numeric END)");
        assertThat(RequetesBreakoutCarto2027.ts("m.meta_fin")).contains("to_timestamp(trim(m.meta_fin)::bigint)");
    }
}
