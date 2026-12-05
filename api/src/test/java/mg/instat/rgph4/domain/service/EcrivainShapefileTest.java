package mg.instat.rgph4.domain.service;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;

/** Le shapefile produit respecte le format ESRI : en-têtes, longueurs, anneaux extérieurs horaires, attributs DBF. */
class EcrivainShapefileTest {

    @Test
    void polygone_et_attributs() throws Exception {
        List<double[]> carre = List.of(new double[]{47.5, -18.9}, new double[]{47.6, -18.9}, new double[]{47.6, -18.8}, new double[]{47.5, -18.8}); // antihoraire, ouvert
        var entite = new EcrivainShapefile.Entite(List.of(carre), List.of(true), Map.of("CODE_ZD", "1161401_1", "MENAGES", 120));
        byte[] zip = EcrivainShapefile.zip("zd", List.of(new EcrivainShapefile.Champ("CODE_ZD", 'C', 16), new EcrivainShapefile.Champ("MENAGES", 'N', 8)), List.of(entite));
        Map<String, byte[]> fichiers = new java.util.HashMap<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry e; while ((e = z.getNextEntry()) != null) fichiers.put(e.getName(), z.readAllBytes());
        }
        assertThat(fichiers.keySet()).containsExactlyInAnyOrder("zd.shp", "zd.shx", "zd.dbf", "zd.prj", "zd.cpg");
        ByteBuffer shp = ByteBuffer.wrap(fichiers.get("zd.shp"));
        assertThat(shp.order(ByteOrder.BIG_ENDIAN).getInt(0)).isEqualTo(9994);
        assertThat(shp.getInt(24) * 2).isEqualTo(fichiers.get("zd.shp").length);
        assertThat(shp.order(ByteOrder.LITTLE_ENDIAN).getInt(32)).isEqualTo(5);
        assertThat(shp.getDouble(36)).isEqualTo(47.5);   // xmin
        assertThat(shp.getDouble(60)).isEqualTo(-18.8);  // ymax
        // enregistrement 1 : type 5, 1 partie, 5 points (anneau fermé), premier point puis sens horaire
        assertThat(shp.order(ByteOrder.BIG_ENDIAN).getInt(100)).isEqualTo(1);
        assertThat(shp.order(ByteOrder.LITTLE_ENDIAN).getInt(108)).isEqualTo(5);
        assertThat(shp.getInt(144)).isEqualTo(1);
        assertThat(shp.getInt(148)).isEqualTo(5);
        double x0 = shp.getDouble(156), y0 = shp.getDouble(164), x1 = shp.getDouble(172), y1 = shp.getDouble(180);
        assertThat(x0).isEqualTo(47.5); assertThat(y0).isEqualTo(-18.9); // anneau fermé puis renversé : nord, est, sud = sens horaire
        assertThat(x1).isEqualTo(47.5); assertThat(y1).isEqualTo(-18.8);
        ByteBuffer shx = ByteBuffer.wrap(fichiers.get("zd.shx")).order(ByteOrder.BIG_ENDIAN);
        assertThat(shx.getInt(100)).isEqualTo(50);
        assertThat(shx.getInt(104)).isEqualTo((fichiers.get("zd.shp").length - 108) / 2);
        byte[] dbf = fichiers.get("zd.dbf");
        ByteBuffer d = ByteBuffer.wrap(dbf).order(ByteOrder.LITTLE_ENDIAN);
        assertThat(d.getInt(4)).isEqualTo(1);
        int entete = d.getShort(8), enreg = d.getShort(10);
        assertThat(entete).isEqualTo(32 + 64 + 1);
        assertThat(enreg).isEqualTo(1 + 16 + 8);
        String ligne = new String(dbf, entete, enreg, StandardCharsets.UTF_8);
        assertThat(ligne).isEqualTo(" 1161401_1            120");
        assertThat(new String(fichiers.get("zd.prj"), StandardCharsets.US_ASCII)).startsWith("GEOGCS[\"GCS_WGS_1984\"");
    }
}
