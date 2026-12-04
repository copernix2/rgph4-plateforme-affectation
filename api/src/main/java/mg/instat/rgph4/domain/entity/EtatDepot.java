package mg.instat.rgph4.domain.entity;

/** État du dépôt d'un fichier (paquet ou manifeste) dans CSWeb, distinct du statut métier du paquet. */
public enum EtatDepot {
    /** Paquet non publié : rien à déposer. */
    SANS_OBJET,
    /** Publié dans la base, fichier pas encore copié dans CSWeb (CSWeb non branché ou dépôt pas encore rejoué). */
    EN_ATTENTE,
    /** Fichier présent dans CSWeb, identique à la version publiée. */
    DEPOSE,
    /** Le dernier dépôt a échoué ; il sera retenté automatiquement. */
    ECHEC
}
