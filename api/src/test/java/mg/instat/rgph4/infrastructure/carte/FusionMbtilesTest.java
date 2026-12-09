package mg.instat.rgph4.infrastructure.carte;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Carte de commune = fusion des cartes de pré-ZD (09/12/2026) : tuiles en double gardées une fois, emprise réunie, zooms étendus. */
class FusionMbtilesTest {

    @TempDir Path dir;

    private Path mbtiles(String nom, String bounds, int zMin, int zMax, int[][] tuiles) throws Exception {
        Path p = dir.resolve(nom);
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + p); Statement st = c.createStatement()) {
            st.execute("CREATE TABLE metadata (name text, value text)");
            st.execute("CREATE TABLE tiles (zoom_level integer, tile_column integer, tile_row integer, tile_data blob)");
            st.execute("INSERT INTO metadata VALUES ('format','jpg'),('bounds','" + bounds + "'),('minzoom','" + zMin + "'),('maxzoom','" + zMax + "')");
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO tiles VALUES (?,?,?,?)")) {
                for (int[] t : tuiles) { ps.setInt(1, t[0]); ps.setInt(2, t[1]); ps.setInt(3, t[2]); ps.setBytes(4, new byte[]{(byte) t[0], (byte) t[1], (byte) t[2]}); ps.executeUpdate(); }
            }
        }
        return p;
    }

    @Test
    void reunitLesTuilesSansDoublonEtEtendLesMetadonnees() throws Exception {
        Path a = mbtiles("a.mbtiles", "47.50,-18.93,47.53,-18.90", 12, 16, new int[][]{{12, 1, 1}, {13, 2, 2}, {14, 4, 4}});
        Path b = mbtiles("b.mbtiles", "47.52,-18.95,47.56,-18.92", 10, 18, new int[][]{{13, 2, 2}, {14, 5, 5}, {18, 9, 9}});
        Path cible = dir.resolve("map_11105.mbtiles");
        FusionMbtiles.Resultat r = new FusionMbtiles().fusionner(List.of(a, b), cible, "map_11105.mbtiles");
        assertThat(r.tuiles()).isEqualTo(5);
        assertThat(r.format()).isEqualTo("jpg");
        assertThat(r.zoomMin()).isEqualTo(10);
        assertThat(r.zoomMax()).isEqualTo(18);
        assertThat(r.emprise()).containsExactly(47.50, -18.95, 47.56, -18.90);
        LecteurMbtiles lecteur = new LecteurMbtiles();
        assertThat(lecteur.probleme(cible)).isEmpty();
        LecteurMbtiles.Metadonnees m = lecteur.metadonnees(cible).orElseThrow();
        assertThat(m.format()).isEqualTo("jpg");
        assertThat(m.zoomMin()).isEqualTo(10);
        assertThat(m.zoomMax()).isEqualTo(18);
        assertThat(m.emprise()).containsExactly(47.50, -18.95, 47.56, -18.90);
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + cible); Statement st = c.createStatement()) {
            var rs = st.executeQuery("SELECT count(*) FROM tiles WHERE zoom_level = 13 AND tile_column = 2 AND tile_row = 2");
            rs.next(); assertThat(rs.getInt(1)).isEqualTo(1);
        }
    }
}
