package mg.instat.rgph4.infrastructure.fichiers;

import mg.instat.rgph4.application.port.LecteurTableaux;
import org.dhatim.fastexcel.reader.ReadableWorkbook;
import org.dhatim.fastexcel.reader.Row;
import org.dhatim.fastexcel.reader.Sheet;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Lit un classeur .xlsx (fastexcel-reader) ou un CSV enregistré par Excel. */
@Component
public class LecteurTableauxFichiers implements LecteurTableaux {

    @Override
    public List<List<String>> lire(String nomFichier, InputStream contenu, String feuille) throws IOException {
        byte[] octets = contenu.readAllBytes();
        if (octets.length >= 4 && ReadableWorkbook.isOOXMLZipHeader(octets)) return classeur(octets, feuille);
        if (octets.length >= 8 && ReadableWorkbook.isOLE2Header(octets))
            throw new IllegalArgumentException("ancien format Excel (.xls) : enregistrez le fichier au format .xlsx ou CSV");
        return csv(texte(octets));
    }

    private static List<List<String>> classeur(byte[] octets, String feuille) throws IOException {
        try (ReadableWorkbook wb = new ReadableWorkbook(new ByteArrayInputStream(octets))) {
            Sheet s = feuille == null ? wb.getFirstSheet() : wb.findSheet(feuille).orElse(wb.getFirstSheet());
            List<List<String>> lignes = new ArrayList<>();
            try (Stream<Row> rows = s.openStream()) {
                rows.forEach(r -> {
                    while (lignes.size() < r.getRowNum() - 1) lignes.add(List.of()); // lignes vides sautées par le classeur
                    List<String> l = new ArrayList<>();
                    for (int i = 0; i < r.getCellCount(); i++) l.add(cellule(r, i));
                    lignes.add(l);
                });
            }
            return lignes;
        }
    }

    private static String cellule(Row r, int i) {
        if (!r.hasCell(i) || r.getCell(i) == null) return "";
        try {
            var n = r.getCellAsNumber(i);
            if (n.isPresent()) {
                BigDecimal b = n.get().stripTrailingZeros();
                return b.scale() <= 0 ? b.toBigInteger().toString() : b.toPlainString();
            }
        } catch (RuntimeException ignore) { /* pas un nombre */ }
        String t = r.getCellText(i);
        return t == null ? "" : t;
    }

    private static String texte(byte[] octets) {
        int debut = octets.length >= 3 && (octets[0] & 0xFF) == 0xEF && (octets[1] & 0xFF) == 0xBB && (octets[2] & 0xFF) == 0xBF ? 3 : 0;
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(octets, debut, octets.length - debut)).toString();
        } catch (CharacterCodingException e) {
            return new String(octets, debut, octets.length - debut, Charset.forName("windows-1252")); // CSV d'Excel « séparateur point-virgule »
        }
    }

    /** CSV à la manière d'Excel : séparateur ; ou , (d'après la première ligne), champs entre guillemets avec "" pour un guillemet. */
    static List<List<String>> csv(String texte) {
        int fin = texte.indexOf('\n');
        String premiere = fin < 0 ? texte : texte.substring(0, fin);
        char sep = premiere.indexOf(';') >= 0 ? ';' : ',';
        List<List<String>> lignes = new ArrayList<>();
        List<String> ligne = new ArrayList<>();
        StringBuilder c = new StringBuilder();
        boolean guillemets = false;
        for (int i = 0; i < texte.length(); i++) {
            char ch = texte.charAt(i);
            if (guillemets) {
                if (ch == '"') {
                    if (i + 1 < texte.length() && texte.charAt(i + 1) == '"') { c.append('"'); i++; } else guillemets = false;
                } else c.append(ch);
            } else if (ch == '"') guillemets = true;
            else if (ch == sep) { ligne.add(c.toString().strip()); c.setLength(0); }
            else if (ch == '\n' || ch == '\r') {
                if (ch == '\r' && i + 1 < texte.length() && texte.charAt(i + 1) == '\n') i++;
                ligne.add(c.toString().strip()); c.setLength(0); lignes.add(ligne); ligne = new ArrayList<>();
            } else c.append(ch);
        }
        if (c.length() > 0 || !ligne.isEmpty()) { ligne.add(c.toString().strip()); lignes.add(ligne); }
        return lignes;
    }
}
