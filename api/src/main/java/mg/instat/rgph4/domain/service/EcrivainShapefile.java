package mg.instat.rgph4.domain.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Écriture d'un shapefile de polygones (ESRI Shapefile, type 5) sans bibliothèque SIG : .shp, .shx, .dbf (champs texte et
 * entiers, UTF-8 avec .cpg) et .prj (WGS 84), livrés dans un zip. Suffisant pour les ZD validées (sprint G11) ; pour des
 * géométries complexes, le GeoJSON reste l'export de référence.
 */
public final class EcrivainShapefile {
    private EcrivainShapefile() {}

    /** Un enregistrement : anneaux (listes de [lon, lat] ; l'anneau extérieur de chaque polygone d'abord, puis ses trous) et attributs. */
    public record Entite(List<List<double[]>> anneaux, List<Boolean> exterieurs, Map<String, Object> attributs) {}
    public record Champ(String nom, char type, int longueur) {}

    private static final String PRJ_WGS84 = "GEOGCS[\"GCS_WGS_1984\",DATUM[\"D_WGS_1984\",SPHEROID[\"WGS_1984\",6378137.0,298.257223563]],PRIMEM[\"Greenwich\",0.0],UNIT[\"Degree\",0.0174532925199433]]";

    /** Produit le zip (nom_base.shp/.shx/.dbf/.prj/.cpg). */
    public static byte[] zip(String nomBase, List<Champ> champs, List<Entite> entites) throws IOException {
        ByteArrayOutputStream zip = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(zip)) {
            for (Map.Entry<String, byte[]> f : fichiers(nomBase, champs, entites).entrySet()) ajouter(z, f.getKey(), f.getValue());
        }
        return zip.toByteArray();
    }

    /** Les cinq fichiers du shapefile (nom_base.shp/.shx/.dbf/.prj/.cpg), dans l'ordre, pour les glisser dans un autre zip. */
    public static Map<String, byte[]> fichiers(String nomBase, List<Champ> champs, List<Entite> entites) throws IOException {
        ByteArrayOutputStream shp = new ByteArrayOutputStream(), shx = new ByteArrayOutputStream();
        double[] bbox = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        List<byte[]> contenus = new ArrayList<>();
        for (Entite e : entites) contenus.add(contenu(e, bbox));
        if (entites.isEmpty()) bbox = new double[]{0, 0, 0, 0};
        int longueurShp = 50, longueurShx = 50 + 4 * entites.size();
        for (byte[] c : contenus) longueurShp += 4 + c.length / 2;
        shp.write(entete(longueurShp, bbox)); shx.write(entete(longueurShx, bbox));
        int offset = 50;
        for (int i = 0; i < contenus.size(); i++) {
            byte[] c = contenus.get(i);
            ByteBuffer rh = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putInt(i + 1).putInt(c.length / 2);
            shp.write(rh.array()); shp.write(c);
            shx.write(ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putInt(offset).putInt(c.length / 2).array());
            offset += 4 + c.length / 2;
        }
        Map<String, byte[]> f = new LinkedHashMap<>();
        f.put(nomBase + ".shp", shp.toByteArray());
        f.put(nomBase + ".shx", shx.toByteArray());
        f.put(nomBase + ".dbf", dbf(champs, entites));
        f.put(nomBase + ".prj", PRJ_WGS84.getBytes(StandardCharsets.US_ASCII));
        f.put(nomBase + ".cpg", "UTF-8".getBytes(StandardCharsets.US_ASCII));
        return f;
    }

    private static void ajouter(ZipOutputStream z, String nom, byte[] octets) throws IOException {
        z.putNextEntry(new ZipEntry(nom)); z.write(octets); z.closeEntry();
    }

    private static byte[] entete(int longueurMots, double[] bbox) {
        ByteBuffer b = ByteBuffer.allocate(100);
        b.order(ByteOrder.BIG_ENDIAN).putInt(9994).putInt(0).putInt(0).putInt(0).putInt(0).putInt(0).putInt(longueurMots);
        b.order(ByteOrder.LITTLE_ENDIAN).putInt(1000).putInt(5).putDouble(bbox[0]).putDouble(bbox[1]).putDouble(bbox[2]).putDouble(bbox[3]).putDouble(0).putDouble(0).putDouble(0).putDouble(0);
        return b.array();
    }

    /** Contenu d'un enregistrement polygone : anneaux extérieurs dans le sens horaire, trous dans le sens antihoraire. */
    private static byte[] contenu(Entite e, double[] bboxGlobal) {
        List<List<double[]>> anneaux = new ArrayList<>();
        for (int i = 0; i < e.anneaux().size(); i++) {
            List<double[]> a = new ArrayList<>(e.anneaux().get(i));
            if (a.isEmpty()) continue;
            double[] p = a.get(0), d = a.get(a.size() - 1);
            if (p[0] != d[0] || p[1] != d[1]) a.add(new double[]{p[0], p[1]});
            boolean horaire = aireSignee(a) < 0;
            boolean exterieur = i >= e.exterieurs().size() || e.exterieurs().get(i);
            if (exterieur != horaire) java.util.Collections.reverse(a);
            anneaux.add(a);
        }
        int nbPoints = anneaux.stream().mapToInt(List::size).sum();
        double[] bb = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        anneaux.forEach(a -> a.forEach(p -> { bb[0] = Math.min(bb[0], p[0]); bb[1] = Math.min(bb[1], p[1]); bb[2] = Math.max(bb[2], p[0]); bb[3] = Math.max(bb[3], p[1]); }));
        if (anneaux.isEmpty()) { bb[0] = bb[1] = bb[2] = bb[3] = 0; }
        bboxGlobal[0] = Math.min(bboxGlobal[0], bb[0]); bboxGlobal[1] = Math.min(bboxGlobal[1], bb[1]); bboxGlobal[2] = Math.max(bboxGlobal[2], bb[2]); bboxGlobal[3] = Math.max(bboxGlobal[3], bb[3]);
        ByteBuffer b = ByteBuffer.allocate(44 + 4 * anneaux.size() + 16 * nbPoints).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(anneaux.isEmpty() ? 0 : 5);
        if (anneaux.isEmpty()) return java.util.Arrays.copyOf(b.array(), 4);
        b.putDouble(bb[0]).putDouble(bb[1]).putDouble(bb[2]).putDouble(bb[3]).putInt(anneaux.size()).putInt(nbPoints);
        int debut = 0;
        for (List<double[]> a : anneaux) { b.putInt(debut); debut += a.size(); }
        for (List<double[]> a : anneaux) for (double[] p : a) b.putDouble(p[0]).putDouble(p[1]);
        return b.array();
    }

    private static double aireSignee(List<double[]> a) {
        double s = 0;
        for (int i = 0; i < a.size() - 1; i++) s += a.get(i)[0] * a.get(i + 1)[1] - a.get(i + 1)[0] * a.get(i)[1];
        return s / 2;
    }

    private static byte[] dbf(List<Champ> champs, List<Entite> entites) {
        int longueurEnreg = 1 + champs.stream().mapToInt(Champ::longueur).sum();
        int longueurEntete = 32 + 32 * champs.size() + 1;
        ByteBuffer b = ByteBuffer.allocate(longueurEntete + longueurEnreg * entites.size() + 1).order(ByteOrder.LITTLE_ENDIAN);
        LocalDate d = LocalDate.now();
        b.put((byte) 0x03).put((byte) (d.getYear() - 1900)).put((byte) d.getMonthValue()).put((byte) d.getDayOfMonth())
                .putInt(entites.size()).putShort((short) longueurEntete).putShort((short) longueurEnreg);
        b.put(new byte[20]);
        for (Champ c : champs) {
            byte[] nom = new byte[11];
            byte[] n = c.nom().getBytes(StandardCharsets.US_ASCII);
            System.arraycopy(n, 0, nom, 0, Math.min(10, n.length));
            b.put(nom).put((byte) c.type()).putInt(0).put((byte) c.longueur()).put((byte) 0).put(new byte[14]);
        }
        b.put((byte) 0x0D);
        for (Entite e : entites) {
            b.put((byte) ' ');
            for (Champ c : champs) {
                Object v = e.attributs().get(c.nom());
                byte[] cellule = new byte[c.longueur()];
                java.util.Arrays.fill(cellule, (byte) ' ');
                if (v != null) {
                    byte[] t = String.valueOf(v).getBytes(StandardCharsets.UTF_8);
                    int l = Math.min(t.length, c.longueur());
                    if (c.type() == 'N') System.arraycopy(t, 0, cellule, c.longueur() - l, l); else System.arraycopy(t, 0, cellule, 0, l);
                }
                b.put(cellule);
            }
        }
        b.put((byte) 0x1A);
        return b.array();
    }
}
