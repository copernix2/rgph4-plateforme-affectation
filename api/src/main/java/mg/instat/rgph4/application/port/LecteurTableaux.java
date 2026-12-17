package mg.instat.rgph4.application.port;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** Lecture d'un fichier tabulaire importé (classeur Excel .xlsx ou CSV) en lignes de cellules texte ; l'implémentation est dans l'infrastructure. */
public interface LecteurTableaux {
    /**
     * Lignes du fichier, en-tête compris, cellules en texte (vide = ""). Pour un classeur, la feuille nommée si elle existe, sinon la
     * première ; un CSV est lu en UTF-8 (ou Windows-1252), séparateur ; ou , et guillemets à la manière d'Excel.
     */
    List<List<String>> lire(String nomFichier, InputStream contenu, String feuille) throws IOException;
}
