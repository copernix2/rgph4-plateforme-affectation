package mg.instat.rgph4.domain.entity;

/** Fichiers cartographiques déposés dans CSWeb pour les tablettes. */
public enum TypePaquet {
    /** Carte raster de la pré-ZD (zone tampon incluse) : map/map_<code>.mbtiles */
    RASTER_PREZD,
    /** Mosaïque vectorielle de la commune (historique) */
    VECTEUR_COMMUNE,
    /** Limite de la pré-ZD : lim/lim_<code>.geojson */
    LIMITE_PREZD,
    /** Limite d'un îlot : lim/ilot_<code>_<ilot>.geojson */
    LIMITE_ILOT,
    /** Tous les îlots de la pré-ZD réunis dans un seul fichier (décision du 06/12/2026) : lim/ilots_<code>.geojson */
    LIMITE_ILOTS_PREZD,
    /** Carte de la commune : map/map_<code commune>.mbtiles */
    CARTE_COMMUNE,
    /** Limite d'une ZD validée (sprint G12) : lim/zd_<code>_<zd>.geojson ; ilotNumero porte le numéro de la ZD */
    LIMITE_ZD;

    public boolean geojson() { return this == LIMITE_PREZD || this == LIMITE_ILOT || this == LIMITE_ILOTS_PREZD || this == LIMITE_ZD; }
}
