package mg.instat.rgph4.infrastructure.carte;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.util.Optional;

/** Lit une tuile raster dans un fichier MBTiles (SQLite, schéma TMS : la ligne est inversée par rapport à XYZ). */
@Slf4j
@Component
public class LecteurMbtiles {

    public Optional<byte[]> tuile(Path mbtiles, int z, int x, int y) {
        if (!Files.isRegularFile(mbtiles)) return Optional.empty();
        long ligneTms = (1L << z) - 1 - y;
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + mbtiles.toAbsolutePath() + "?open_mode=1");
             PreparedStatement ps = c.prepareStatement("SELECT tile_data FROM tiles WHERE zoom_level = ? AND tile_column = ? AND tile_row = ?")) {
            ps.setInt(1, z); ps.setInt(2, x); ps.setLong(3, ligneTms);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? Optional.ofNullable(rs.getBytes(1)) : Optional.empty(); }
        } catch (SQLException e) {
            log.error("Lecture MBTiles {} impossible : {}", mbtiles.getFileName(), e.getMessage());
            throw new LectureMbtilesException(mbtiles, e);
        }
    }

    /** Le fichier est là mais illisible (disque, SQLite corrompu) : à distinguer d'une tuile absente, et sans cache côté client. */
    public static class LectureMbtilesException extends RuntimeException {
        public LectureMbtilesException(Path p, Exception cause) { super("Carte " + p.getFileName() + " illisible sur le serveur : " + cause.getMessage(), cause); }
    }

    /** Format des tuiles (png, jpg, webp) et emprise [ouest, sud, est, nord] déclarés dans les métadonnées. */
    public Optional<Metadonnees> metadonnees(Path mbtiles) {
        if (!Files.isRegularFile(mbtiles)) return Optional.empty();
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + mbtiles.toAbsolutePath() + "?open_mode=1");
             Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT name, value FROM metadata")) {
            String format = "png", bounds = null; Integer minZ = null, maxZ = null;
            while (rs.next()) {
                switch (rs.getString(1)) {
                    case "format" -> format = rs.getString(2);
                    case "bounds" -> bounds = rs.getString(2);
                    case "minzoom" -> minZ = Integer.valueOf(rs.getString(2).trim());
                    case "maxzoom" -> maxZ = Integer.valueOf(rs.getString(2).trim());
                    default -> { }
                }
            }
            double[] b = null;
            if (bounds != null) { String[] t = bounds.split(","); if (t.length == 4) { b = new double[4]; for (int i = 0; i < 4; i++) b[i] = Double.parseDouble(t[i].trim()); } }
            return Optional.of(new Metadonnees(format, b, minZ, maxZ));
        } catch (Exception e) {
            log.error("Métadonnées MBTiles {} illisibles : {}", mbtiles.getFileName(), e.getMessage());
            throw new LectureMbtilesException(mbtiles, e);
        }
    }

    /**
     * Vérifie, en lecture seule, que le fichier est une base SQLite au schéma MBTiles (tables ou vues « metadata » et
     * « tiles »). Renvoie la raison du refus, ou vide si le fichier est exploitable.
     */
    public Optional<String> probleme(Path mbtiles) {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + mbtiles.toAbsolutePath() + "?open_mode=1");
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT lower(name) FROM sqlite_master WHERE type IN ('table','view') AND lower(name) IN ('metadata','tiles')")) {
            java.util.Set<String> noms = new java.util.HashSet<>();
            while (rs.next()) noms.add(rs.getString(1));
            if (!noms.contains("metadata") || !noms.contains("tiles")) return Optional.of("schéma MBTiles absent (tables metadata et tiles attendues)");
            return Optional.empty();
        } catch (SQLException e) {
            return Optional.of("base SQLite illisible : " + e.getMessage());
        }
    }

    public record Metadonnees(String format, double[] emprise, Integer zoomMin, Integer zoomMax) {}
}
