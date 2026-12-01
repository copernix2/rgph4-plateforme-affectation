package mg.instat.rgph4.domain.service;

import mg.instat.rgph4.domain.entity.TypePaquet;

/**
 * Règles de nommage des fichiers lus par l'application CSPro des tablettes dans CSWeb (convention retenue le 01/12/2026) :
 *  - carte raster de la pré-ZD : files/map/map_xxxxxxx.mbtiles
 *  - limite de la pré-ZD       : files/lim/lim_xxxxxxx.geojson
 *  - limite d'un îlot          : files/lim/ilot_xxxxxxx_zzzz.geojson
 * où xxxxxxx est le code de la pré-ZD sans séparateur (ex. 1101_007 → 1101007) et zzzz le numéro de l'îlot.
 * Les chemins sont relatifs à la racine des fichiers CSWeb (préfixe « files/ » de l'API).
 */
public final class NommageCsweb {
    private NommageCsweb() {}

    public static final String DOSSIER_CARTES = "map";
    public static final String DOSSIER_LIMITES = "lim";

    /** Code CSWeb d'une pré-ZD : le code plateforme sans le tiret bas. */
    public static String codeCsweb(String codePreZd) { return codePreZd.replace("_", ""); }

    public static String nomFichier(TypePaquet type, String codePreZd, String ilot) {
        String c = codeCsweb(codePreZd);
        return switch (type) {
            case RASTER_PREZD -> "map_" + c + ".mbtiles";
            case LIMITE_PREZD -> "lim_" + c + ".geojson";
            case LIMITE_ILOT -> "ilot_" + c + "_" + ilot + ".geojson";
            case VECTEUR_COMMUNE -> throw new IllegalArgumentException("La mosaïque vectorielle n'est pas rattachée à une pré-ZD");
        };
    }

    /** Chemin dans CSWeb, relatif à la racine des fichiers. */
    public static String chemin(TypePaquet type, String codePreZd, String ilot) {
        return (type == TypePaquet.RASTER_PREZD ? DOSSIER_CARTES : DOSSIER_LIMITES) + "/" + nomFichier(type, codePreZd, ilot);
    }
}
