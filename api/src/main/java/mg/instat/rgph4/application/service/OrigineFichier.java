package mg.instat.rgph4.application.service;

import mg.instat.rgph4.domain.entity.EtatDepot;

/**
 * D'où vient un fichier enregistré comme paquet : déposé par un utilisateur dans l'écran Paquets (à publier dans CSWeb),
 * ou trouvé directement dans le dossier de fichiers de CSWeb (déjà en place : rien à déposer).
 */
record OrigineFichier(String auteur, EtatDepot depot, String commentaire) {
    static final String AUTEUR_CSWEB = "csweb";

    static OrigineFichier utilisateur(String login, String nomOrigine) {
        return new OrigineFichier(login, EtatDepot.EN_ATTENTE, "Déposé sous le nom " + nomOrigine);
    }

    static final String AUTEUR_PLATEFORME = "plateforme";

    /** Fichier produit par la plateforme elle-même (ex. carte de commune fusionnée) ; le commentaire décrit les sources. */
    static OrigineFichier plateforme(String commentaire) {
        return new OrigineFichier(AUTEUR_PLATEFORME, EtatDepot.EN_ATTENTE, commentaire);
    }

    static OrigineFichier csweb() {
        return new OrigineFichier(AUTEUR_CSWEB, EtatDepot.DEPOSE, "Trouvé dans le dossier de fichiers de CSWeb (dépôt direct)");
    }

    boolean dejaDansCsweb() { return depot == EtatDepot.DEPOSE; }
}
