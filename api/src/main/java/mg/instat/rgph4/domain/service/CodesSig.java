package mg.instat.rgph4.domain.service;

import java.util.Locale;

/**
 * Correspondance entre les codes du labo SIG (attributs des shapefiles lim_com, lim_fkt, lim_pzd, lim_ilot, bati_com)
 * et les codes de la plateforme : commune C_COM_N (5 chiffres : province, région, district, commune), pré-ZD C_ZDR = commune + 3
 * chiffres (plateforme : COMMUNE_PPP), îlot LILOT (3 chiffres) + extension EXT (00 = aucune), bâtiment CODEBATI (16 chiffres).
 */
public final class CodesSig {
    private CodesSig() {}

    /** Nom de la province (ex-faritany) d'après le premier chiffre d'un code commune, région ou district ; vide si inconnu. */
    public static String nomProvince(String code) {
        if (code == null || code.isBlank()) return "";
        return switch (code.trim().charAt(0)) {
            case '1' -> "Antananarivo"; case '2' -> "Antsiranana"; case '3' -> "Fianarantsoa";
            case '4' -> "Mahajanga"; case '5' -> "Toamasina"; case '6' -> "Toliara"; default -> "";
        };
    }

    /** « 11614002 » → « 11614_002 » ; un code déjà au format plateforme est rendu tel quel. */
    public static String codePreZd(String cZdr) {
        String c = cZdr == null ? "" : cZdr.trim();
        if (c.contains("_")) return c;
        if (c.length() < 4) throw new IllegalArgumentException("Code de pré-ZD SIG invalide : « " + cZdr + " »");
        return c.substring(0, c.length() - 3) + "_" + c.substring(c.length() - 3);
    }

    /** Numéro d'îlot : LILOT sur 3 chiffres, suivi de l'extension si elle n'est pas « 00 » (ex. 029, 029-01). */
    public static String numeroIlot(String lilot, String ext) {
        String n = lilot == null ? "" : lilot.trim();
        if (n.matches("[0-9]+")) n = String.format("%03d", Integer.parseInt(n));
        String e = ext == null ? "" : ext.trim();
        return e.isEmpty() || e.matches("0+") ? n : n + "-" + e;
    }

    /** MILIEU du labo SIG : 1 = urbain, 2 = rural. */
    public static String milieu(String code) {
        if (code == null) return null;
        return switch (code.trim()) { case "1" -> "URBAIN"; case "2" -> "RURAL"; default -> code.trim().isEmpty() ? null : code.trim().toUpperCase(Locale.ROOT); };
    }

    /** « ANTANANARIVO AVARADRANO » → « Antananarivo Avaradrano ». */
    public static String libelle(String brut) {
        if (brut == null) return null;
        StringBuilder s = new StringBuilder();
        boolean debut = true;
        for (char ch : brut.trim().toLowerCase(Locale.ROOT).toCharArray()) {
            s.append(debut ? Character.toUpperCase(ch) : ch);
            debut = ch == ' ' || ch == '-' || ch == '\'';
        }
        return s.toString();
    }
}
