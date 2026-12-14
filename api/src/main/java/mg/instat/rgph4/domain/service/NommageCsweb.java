package mg.instat.rgph4.domain.service;

import mg.instat.rgph4.domain.entity.TypePaquet;

/**
 * Règles de nommage des fichiers lus par l'application CSPro des tablettes dans CSWeb (convention retenue le 01/12/2026) :
 *  - carte raster de la pré-ZD : files/map/map_xxxxxxx.mbtiles
 *  - limite de la pré-ZD       : files/lim/lim_xxxxxxx.geojson
 *  - limite d'un îlot          : files/lim/ilot_xxxxxxx_zzzz.geojson
 *  - tous les îlots réunis     : files/lim/ilots_xxxxxxx.geojson (un seul téléchargement par pré-ZD ; décision du 06/12/2026)
 *  - limite d'une ZD validée   : files/lim/zd_xxxxxxx_nn.geojson (sprint G12)
 *  - carte de la commune       : files/map/map_ccccc.mbtiles (ccccc = code de la commune, 5 chiffres ; demande du 03/12/2026)
 * où xxxxxxx est le code de la pré-ZD sans séparateur (ex. 1101_007 → 1101007) et zzzz le numéro de l'îlot.
 * Les chemins sont relatifs à la racine des fichiers CSWeb (préfixe « files/ » de l'API).
 */
public final class NommageCsweb {
    private NommageCsweb() {}

    public static final String DOSSIER_CARTES = "map";
    public static final String DOSSIER_LIMITES = "lim";

    /** Code CSWeb d'une pré-ZD : le code plateforme sans le tiret bas. */
    public static String codeCsweb(String codePreZd) { return codePreZd.replace("_", ""); }

    /** Code complet d'un îlot, tel que la tablette le cite dans une ZD (ZDI_ILOT, 13 car.) : code CSWeb de la pré-ZD + numéro d'îlot. */
    public static String codeIlot(String codePreZd, String numeroIlot) { return codeCsweb(codePreZd) + numeroIlot; }

    /**
     * Numéro d'îlot de la tablette (AF_ILOT, BT_ILOT, IL_ILOT, fin de ZDI_ILOT) : LILOT sur 3 + EXT sur 2,
     * à partir du numéro de la base (« 001 » ou « 001-2 ») → « 00100 », « 00102 ». Hors de ce format : inchangé.
     */
    public static String numeroIlotTablette(String numero) {
        String n = numero == null ? "" : numero.trim();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("([0-9]+)(?:-([0-9]+))?").matcher(n);
        if (!m.matches() || m.group(1).length() > 9 || (m.group(2) != null && m.group(2).length() > 9)) return n;
        int lilot = Integer.parseInt(m.group(1)), ext = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        if (lilot > 999 || ext > 99) return n;
        return String.format("%03d%02d", lilot, ext);
    }

    public static String nomFichier(TypePaquet type, String codePreZd, String ilot) {
        String c = codeCsweb(codePreZd);
        return switch (type) {
            case RASTER_PREZD -> "map_" + c + ".mbtiles";
            case LIMITE_PREZD -> "lim_" + c + ".geojson";
            case LIMITE_ILOT -> "ilot_" + c + "_" + ilot + ".geojson";
            case LIMITE_ILOTS_PREZD -> "ilots_" + c + ".geojson";
            case LIMITE_ZD -> "zd_" + c + "_" + ilot + ".geojson";
            case VECTEUR_COMMUNE, CARTE_COMMUNE -> throw new IllegalArgumentException(type + " n'est pas rattaché à une pré-ZD");
        };
    }

    /** Nom du fichier de la carte d'une commune dans CSWeb. */
    public static String nomCarteCommune(String codeCommune) { return "map_" + codeCommune + ".mbtiles"; }

    /** Chemin de la carte d'une commune dans CSWeb, relatif à la racine des fichiers. */
    public static String cheminCarteCommune(String codeCommune) { return DOSSIER_CARTES + "/" + nomCarteCommune(codeCommune); }

    /** Code de commune lu dans un nom de fichier map_ccccc.mbtiles (5 chiffres ; 4 pour les communes de démonstration), sinon null. */
    public static String communeDeCarte(String nomFichier) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^map_([0-9]{4,5})\\.mbtiles$", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(nomFichier);
        return m.matches() ? m.group(1) : null;
    }

    /** Chemin dans CSWeb, relatif à la racine des fichiers. */
    public static String chemin(TypePaquet type, String codePreZd, String ilot) {
        return (type == TypePaquet.RASTER_PREZD ? DOSSIER_CARTES : DOSSIER_LIMITES) + "/" + nomFichier(type, codePreZd, ilot);
    }
}
