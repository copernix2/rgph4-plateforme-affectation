package mg.instat.rgph4.application.port;

import java.nio.file.Path;
import java.util.Set;

/** Ce que la couche application attend de CSWeb (fichiers et comptes) ; l'implémentation HTTP ou volume est dans l'infrastructure. */
public interface PasserelleCsweb {
    /** CSWeb est branché sur la plateforme (sinon les dépôts restent en attente). */
    boolean actif();
    /** Dossier racine des fichiers de la plateforme dans CSWeb (RGPH4). */
    String racine();
    /** Copie un fichier à un chemin relatif à la racine des fichiers CSWeb ; lève une exception en cas d'échec. */
    void deposerFichier(String cheminRelatif, Path source);
    /** Noms des fichiers présents dans un dossier CSWeb (relatif à la racine), ou vide si CSWeb est injoignable. */
    Set<String> fichiersPresents(String dossier);
    /** Fichier CSWeb lisible directement par la plateforme (mode volume), relatif à la racine des fichiers ; vide sinon. */
    java.util.Optional<Path> fichierLocal(String cheminRelatif);
    /** La plateforme lit directement le dossier de fichiers de CSWeb (mode volume, dossier présent). */
    boolean fichiersLisibles();
    /** Crée ou met à jour le compte de synchronisation CSWeb d'un utilisateur de tablette. */
    void enregistrerCompte(String login, String prenom, String nom, String email, String telephone, String motDePasse);
    /** Supprime le compte de synchronisation CSWeb (sans erreur s'il n'existe pas). */
    void supprimerCompte(String login);
    /**
     * Écrit des cas CSPro dans un dictionnaire de CSWeb (ajout, mise à jour ou suppression selon le cas) ; lève une exception si
     * CSWeb refuse (dictionnaire non déclaré, compte sans droit de synchronisation…).
     */
    void deposerCas(String dictionnaire, java.util.List<mg.instat.rgph4.domain.service.cspro.CasCspro> cas);
    /** Déclare (ou met à jour) un dictionnaire dans CSWeb à partir du texte de son .dcf (POST /dictionaries/). */
    void declarerDictionnaire(String contenuDcf);

    /** Cas déjà présents dans CSWeb pour un dictionnaire et un univers (guid, texte, horloge), par clé ; vide si le dictionnaire est inconnu. */
    java.util.Map<String, mg.instat.rgph4.domain.service.cspro.CasCspro.Distant> casDistants(String dictionnaire, String univers);
}
