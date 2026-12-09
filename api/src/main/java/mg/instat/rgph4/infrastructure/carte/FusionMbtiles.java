package mg.instat.rgph4.infrastructure.carte;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.util.List;
import java.util.Locale;

/**
 * Réunit plusieurs MBTiles en un seul (carte de commune produite à partir des cartes de pré-ZD, décision du 09/12/2026).
 * Les cartes sortent du même script QGIS (mêmes tuiles rendues entières, même format) : une tuile présente dans deux
 * fichiers est identique, la première trouvée est gardée (INSERT OR IGNORE). Métadonnées : format du premier fichier,
 * emprise = union des emprises, zooms = min et max des zooms déclarés (ou constatés dans les tuiles).
 */
@Component
public class FusionMbtiles {

    public record Resultat(long tuiles, String format, double[] emprise, int zoomMin, int zoomMax) {}

    public Resultat fusionner(List<Path> sources, Path cible, String nom) throws IOException {
        if (sources.isEmpty()) throw new IllegalArgumentException("Aucune carte à fusionner");
        Files.deleteIfExists(cible);
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + cible.toAbsolutePath())) {
            c.setAutoCommit(false);
            try (Statement st = c.createStatement()) {
                st.execute("CREATE TABLE metadata (name text, value text)");
                st.execute("CREATE TABLE tiles (zoom_level integer, tile_column integer, tile_row integer, tile_data blob)");
                st.execute("CREATE UNIQUE INDEX tile_index ON tiles (zoom_level, tile_column, tile_row)");
            }
            String format = null;
            double[] emprise = null;
            Integer zMin = null, zMax = null;
            int i = 0;
            for (Path s : sources) {
                String alias = "s" + (i++);
                try (PreparedStatement ps = c.prepareStatement("ATTACH DATABASE ? AS " + alias)) { ps.setString(1, s.toAbsolutePath().toString()); ps.execute(); }
                try (Statement st = c.createStatement()) {
                    try (ResultSet rs = st.executeQuery("SELECT name, value FROM " + alias + ".metadata")) {
                        while (rs.next()) {
                            String n = rs.getString(1), v = rs.getString(2);
                            if (v == null) continue;
                            switch (n) {
                                case "format" -> { if (format == null) format = v; }
                                case "bounds" -> emprise = union(emprise, lireEmprise(v));
                                case "minzoom" -> zMin = zMin == null ? entier(v) : Math.min(zMin, entier(v));
                                case "maxzoom" -> zMax = zMax == null ? entier(v) : Math.max(zMax, entier(v));
                                default -> { }
                            }
                        }
                    }
                    st.execute("INSERT OR IGNORE INTO tiles (zoom_level, tile_column, tile_row, tile_data) SELECT zoom_level, tile_column, tile_row, tile_data FROM " + alias + ".tiles");
                    c.commit(); // DETACH est refusé dans une transaction ouverte
                    st.execute("DETACH DATABASE " + alias);
                }
            }
            long tuiles;
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT count(*), min(zoom_level), max(zoom_level) FROM tiles")) {
                rs.next(); tuiles = rs.getLong(1);
                if (zMin == null) zMin = rs.getInt(2);
                if (zMax == null) zMax = rs.getInt(3);
            }
            if (format == null) format = "png";
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO metadata (name, value) VALUES (?, ?)")) {
                ajouter(ps, "name", nom); ajouter(ps, "format", format); ajouter(ps, "type", "baselayer"); ajouter(ps, "version", "1");
                ajouter(ps, "description", "Fusion de " + sources.size() + " carte(s) de pré-ZD par la plateforme RGPH-4");
                ajouter(ps, "minzoom", String.valueOf(zMin)); ajouter(ps, "maxzoom", String.valueOf(zMax));
                if (emprise != null) {
                    ajouter(ps, "bounds", String.format(Locale.ROOT, "%.6f,%.6f,%.6f,%.6f", emprise[0], emprise[1], emprise[2], emprise[3]));
                    ajouter(ps, "center", String.format(Locale.ROOT, "%.6f,%.6f,%d", (emprise[0] + emprise[2]) / 2, (emprise[1] + emprise[3]) / 2, zMin));
                }
            }
            c.commit();
            c.setAutoCommit(true);
            try (Statement st = c.createStatement()) { st.execute("VACUUM"); }
            return new Resultat(tuiles, format, emprise, zMin, zMax);
        } catch (SQLException e) {
            Files.deleteIfExists(cible);
            throw new IOException("Fusion MBTiles impossible : " + e.getMessage(), e);
        }
    }

    private static void ajouter(PreparedStatement ps, String n, String v) throws SQLException { ps.setString(1, n); ps.setString(2, v); ps.executeUpdate(); }
    private static int entier(String v) { return Integer.parseInt(v.trim()); }

    static double[] lireEmprise(String bounds) {
        String[] t = bounds.split(",");
        if (t.length != 4) return null;
        double[] b = new double[4];
        for (int i = 0; i < 4; i++) b[i] = Double.parseDouble(t[i].trim());
        return b;
    }

    static double[] union(double[] a, double[] b) {
        if (b == null) return a;
        if (a == null) return b;
        return new double[]{Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.max(a[2], b[2]), Math.max(a[3], b[3])};
    }
}
