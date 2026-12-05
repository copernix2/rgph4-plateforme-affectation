package mg.instat.rgph4.application.port;

import mg.instat.rgph4.application.dto.Vues;

/** Met en page un rapport de coordination (sprint G9) ; l'implémentation choisit la bibliothèque PDF. */
public interface RedacteurRapport {
    byte[] pdf(Vues.RapportHebdo rapport);
}
