package mg.instat.rgph4.application.port;

import java.nio.file.Path;

/** Volume local où la plateforme garde les fichiers reçus (paquets de cartes, limites, cartes communales) avant leur dépôt dans CSWeb. */
public interface StockageFichiers {
    /** Dossier racine du stockage ; les sous-dossiers suivent le code commune puis le code pré-ZD. */
    Path racine();
}
