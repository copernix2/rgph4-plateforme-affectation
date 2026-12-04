package mg.instat.rgph4.application.port;

import java.nio.file.Path;

/** Ce que la couche application attend de CSWeb pour les fichiers ; l'implémentation HTTP ou volume est dans l'infrastructure. */
public interface PasserelleCsweb {
    /** CSWeb est branché sur la plateforme (sinon les dépôts restent en attente). */
    boolean actif();
    /** Dossier racine des fichiers de la plateforme dans CSWeb (RGPH4). */
    String racine();
    /** Copie un fichier à un chemin relatif à la racine des fichiers CSWeb ; lève une exception en cas d'échec. */
    void deposerFichier(String cheminRelatif, Path source);
}
