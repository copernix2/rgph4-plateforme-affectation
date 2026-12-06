package mg.instat.rgph4.domain.service;

import mg.instat.rgph4.domain.entity.TypePaquet;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Convention du 01/12/2026 : map/map_xxxxxxx.mbtiles, lim/lim_xxxxxxx.geojson, lim/ilot_xxxxxxx_zzzz.geojson. */
class NommageCswebTest {

    @Test
    void cheminsLusParLaTablette() {
        assertThat(NommageCsweb.codeCsweb("11614_004")).isEqualTo("11614004");
        assertThat(NommageCsweb.chemin(TypePaquet.RASTER_PREZD, "11614_004", null)).isEqualTo("map/map_11614004.mbtiles");
        assertThat(NommageCsweb.chemin(TypePaquet.LIMITE_PREZD, "11614_004", null)).isEqualTo("lim/lim_11614004.geojson");
        assertThat(NommageCsweb.chemin(TypePaquet.LIMITE_ILOT, "11614_004", "029")).isEqualTo("lim/ilot_11614004_029.geojson");
        assertThat(NommageCsweb.chemin(TypePaquet.LIMITE_ILOTS_PREZD, "11614_004", null)).isEqualTo("lim/ilots_11614004.geojson");
    }

    @Test
    void laMosaiqueDeCommuneNestPasUnFichierDePreZd() {
        assertThatThrownBy(() -> NommageCsweb.nomFichier(TypePaquet.VECTEUR_COMMUNE, "11614_004", null)).isInstanceOf(IllegalArgumentException.class);
    }
}
