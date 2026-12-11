package mg.instat.rgph4.infrastructure.sig;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Lecteur minimal de shapefiles ESRI (couche = .shp + .dbf, en WGS84) : points, multipoints et polygones (avec ou sans Z/M).
 * Chaque entité est rendue avec ses attributs (texte) et sa géométrie en GeoJSON. Sans dépendance externe : les fichiers du
 * labo SIG sont lus tels quels dans un zip, le reste (validité, union, projection) est confié à PostGIS.
 */
public final class LecteurShapefile {
    private LecteurShapefile() {}

    public record Entite(Map<String, String> attributs, String geometrieGeoJson) {}

    /** @param cpg contenu du .cpg (facultatif) : nom du jeu de caractères du .dbf, UTF-8 par défaut. */
    public static List<Entite> lire(byte[] shp, byte[] dbf, byte[] cpg) throws IOException {
        List<String> geoms = lireGeometries(shp);
        List<Map<String, String>> attrs = LecteurDbf.lire(dbf, jeu(cpg));
        if (attrs.size() != geoms.size())
            throw new IOException("Shapefile incohérent : " + geoms.size() + " géométries pour " + attrs.size() + " enregistrements");
        List<Entite> res = new ArrayList<>(geoms.size());
        for (int i = 0; i < geoms.size(); i++) res.add(new Entite(attrs.get(i), geoms.get(i)));
        return res;
    }

    private static Charset jeu(byte[] cpg) {
        if (cpg == null) return StandardCharsets.UTF_8;
        String nom = new String(cpg, StandardCharsets.US_ASCII).trim();
        try { return Charset.forName(nom); } catch (RuntimeException e) { return StandardCharsets.UTF_8; }
    }

    /** Géométries dans l'ordre des enregistrements ; null pour un enregistrement vide. */
    static List<String> lireGeometries(byte[] shp) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(shp);
        if (b.remaining() < 100 || b.order(ByteOrder.BIG_ENDIAN).getInt(0) != 9994) throw new IOException("Fichier .shp invalide");
        int longueur = b.getInt(24) * 2;
        b.order(ByteOrder.LITTLE_ENDIAN);
        int version = b.getInt(28), typeCouche = b.getInt(32);
        if (version != 1000) throw new IOException("Version de shapefile non prise en charge : " + version);
        List<String> res = new ArrayList<>();
        int pos = 100;
        while (pos + 8 <= Math.min(longueur, shp.length)) {
            b.order(ByteOrder.BIG_ENDIAN);
            int tailleMots = b.getInt(pos + 4);
            int debut = pos + 8, fin = debut + tailleMots * 2;
            b.order(ByteOrder.LITTLE_ENDIAN);
            int type = b.getInt(debut);
            res.add(switch (type) {
                case 0 -> null;
                case 1, 11, 21 -> point(b, debut + 4);
                case 8, 18, 28 -> multipoint(b, debut);
                case 5, 15, 25 -> polygone(b, debut);
                default -> throw new IOException("Type de géométrie non pris en charge : " + type + " (couche de type " + typeCouche + ")");
            });
            pos = fin;
        }
        return res;
    }

    private static String point(ByteBuffer b, int p) { return "{\"type\":\"Point\",\"coordinates\":" + coord(b.getDouble(p), b.getDouble(p + 8)) + "}"; }

    private static String multipoint(ByteBuffer b, int debut) {
        int n = b.getInt(debut + 36);
        StringBuilder s = new StringBuilder("{\"type\":\"MultiPoint\",\"coordinates\":[");
        for (int i = 0; i < n; i++) { if (i > 0) s.append(','); s.append(coord(b.getDouble(debut + 40 + i * 16), b.getDouble(debut + 48 + i * 16))); }
        return s.append("]}").toString();
    }

    /** Anneaux ESRI : extérieurs dans le sens horaire, trous dans le sens antihoraire ; un trou va au polygone qui le contient. */
    private static String polygone(ByteBuffer b, int debut) {
        int nAnneaux = b.getInt(debut + 36), nPoints = b.getInt(debut + 40);
        int[] index = new int[nAnneaux + 1];
        for (int i = 0; i < nAnneaux; i++) index[i] = b.getInt(debut + 44 + i * 4);
        index[nAnneaux] = nPoints;
        int base = debut + 44 + nAnneaux * 4;
        List<double[][]> exterieurs = new ArrayList<>(), trous = new ArrayList<>();
        for (int i = 0; i < nAnneaux; i++) {
            double[][] anneau = new double[index[i + 1] - index[i]][];
            for (int k = 0; k < anneau.length; k++) anneau[k] = new double[]{b.getDouble(base + (index[i] + k) * 16), b.getDouble(base + (index[i] + k) * 16 + 8)};
            if (anneau.length < 4) continue;
            (aireSignee(anneau) < 0 ? exterieurs : trous).add(anneau);
        }
        if (exterieurs.isEmpty() && !trous.isEmpty()) { exterieurs.addAll(trous); trous.clear(); } // orientation inverse : tout en extérieur
        List<List<double[][]>> polys = new ArrayList<>();
        for (double[][] e : exterieurs) { List<double[][]> p = new ArrayList<>(); p.add(e); polys.add(p); }
        for (double[][] t : trous) {
            int cible = 0;
            for (int i = 0; i < exterieurs.size(); i++) if (contient(exterieurs.get(i), t[0])) { cible = i; break; }
            if (!polys.isEmpty()) polys.get(cible).add(t);
        }
        StringBuilder s = new StringBuilder("{\"type\":\"MultiPolygon\",\"coordinates\":[");
        for (int i = 0; i < polys.size(); i++) {
            if (i > 0) s.append(',');
            s.append('[');
            for (int j = 0; j < polys.get(i).size(); j++) {
                if (j > 0) s.append(',');
                s.append('[');
                double[][] a = polys.get(i).get(j);
                for (int k = 0; k < a.length; k++) { if (k > 0) s.append(','); s.append(coord(a[k][0], a[k][1])); }
                s.append(']');
            }
            s.append(']');
        }
        return s.append("]}").toString();
    }

    private static double aireSignee(double[][] a) {
        double s = 0;
        for (int i = 0; i < a.length - 1; i++) s += a[i][0] * a[i + 1][1] - a[i + 1][0] * a[i][1];
        return s / 2;
    }

    private static boolean contient(double[][] anneau, double[] p) {
        boolean dedans = false;
        for (int i = 0, j = anneau.length - 1; i < anneau.length; j = i++) {
            if ((anneau[i][1] > p[1]) != (anneau[j][1] > p[1])
                    && p[0] < (anneau[j][0] - anneau[i][0]) * (p[1] - anneau[i][1]) / (anneau[j][1] - anneau[i][1]) + anneau[i][0]) dedans = !dedans;
        }
        return dedans;
    }

    private static String coord(double x, double y) {
        return "[" + String.format(Locale.ROOT, "%.7f", x) + "," + String.format(Locale.ROOT, "%.7f", y) + "]";
    }
}
