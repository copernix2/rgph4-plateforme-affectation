package mg.instat.rgph4.infrastructure.sig;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.util.*;

/** Lecteur minimal de tables dBase III/IV (.dbf d'un shapefile) : toutes les valeurs sont rendues en texte, sans espaces de bord. */
public final class LecteurDbf {
    private LecteurDbf() {}

    public static List<Map<String, String>> lire(byte[] dbf, Charset jeu) throws IOException {
        if (dbf.length < 32) throw new IOException("Fichier .dbf invalide");
        ByteBuffer b = ByteBuffer.wrap(dbf).order(ByteOrder.LITTLE_ENDIAN);
        int nEnreg = b.getInt(4), tailleEntete = b.getShort(8) & 0xFFFF, tailleEnreg = b.getShort(10) & 0xFFFF;
        List<String> noms = new ArrayList<>();
        List<Character> types = new ArrayList<>();
        List<Integer> longueurs = new ArrayList<>();
        int pos = 32;
        while (pos + 32 <= tailleEntete && dbf[pos] != 0x0D) {
            int fin = 0;
            while (fin < 11 && dbf[pos + fin] != 0) fin++;
            noms.add(new String(dbf, pos, fin, jeu));
            types.add((char) dbf[pos + 11]);
            longueurs.add(dbf[pos + 16] & 0xFF);
            pos += 32;
        }
        List<Map<String, String>> res = new ArrayList<>(Math.max(0, nEnreg));
        int p = tailleEntete;
        for (int i = 0; i < nEnreg && p + tailleEnreg <= dbf.length; i++, p += tailleEnreg) {
            if (dbf[p] == '*') continue; // enregistrement supprimé
            Map<String, String> ligne = new LinkedHashMap<>();
            int c = p + 1;
            for (int k = 0; k < noms.size(); k++) {
                String v = new String(dbf, c, longueurs.get(k), jeu).trim();
                if (types.get(k) == 'N' || types.get(k) == 'F') v = nombre(v);
                ligne.put(noms.get(k), v);
                c += longueurs.get(k);
            }
            res.add(ligne);
        }
        return res;
    }

    /** « 2.00000000000e+00 » → « 2 », « 1.5e+00 » → « 1.5 » ; les entiers restent tels quels. */
    private static String nombre(String v) {
        if (v.isEmpty() || !(v.contains("e") || v.contains("E") || v.contains("."))) return v;
        try {
            double d = Double.parseDouble(v);
            return d == Math.rint(d) && Math.abs(d) < 1e15 ? String.valueOf((long) d) : String.valueOf(d);
        } catch (NumberFormatException e) { return v; }
    }
}
