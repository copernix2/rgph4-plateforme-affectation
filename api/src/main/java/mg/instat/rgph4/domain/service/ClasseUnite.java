package mg.instat.rgph4.domain.service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Classe d'affichage d'une unité de dénombrement sur la carte de pré-ZD et dans le panneau « Par type » (demande d'Oumar
 * du 10/12/2026 : points en couleur suivant le type de bâtiment). Un bâtiment (P00 = 1) est classé par sa forme extérieure
 * (Q01A : précaire, en dur, en bande, immeuble, en construction) ; les autres unités par leur type P00 (infrastructure hors
 * structure, site sans-abri, point à supprimer, point de repère). Clés stables, couleurs posées côté interface.
 */
public final class ClasseUnite {
    private ClasseUnite() {}

    /** Clé → libellé, dans l'ordre d'affichage de la légende. */
    public static final Map<String, String> LIBELLES = new LinkedHashMap<>();
    static {
        LIBELLES.put("B1", "Bâtiment en matériaux précaires");
        LIBELLES.put("B2", "Bâtiment en dur");
        LIBELLES.put("B3", "Bâtiments en bande");
        LIBELLES.put("B4", "Immeuble");
        LIBELLES.put("B5", "Bâtiment en construction");
        LIBELLES.put("B0", "Bâtiment (forme non renseignée)");
        LIBELLES.put("T2", "Infrastructure hors structure");
        LIBELLES.put("T3", "Site de sans-abri");
        LIBELLES.put("T4", "Point à supprimer");
        LIBELLES.put("T5", "Point de repère");
        LIBELLES.put("T0", "Autre");
    }

    /** Clé de classe d'une unité : « B » + forme pour un bâtiment, « T » + type sinon. */
    public static String de(int type, Integer forme) {
        if (type == 1) return forme != null && forme >= 1 && forme <= 5 ? "B" + forme : "B0";
        return type >= 2 && type <= 5 ? "T" + type : "T0";
    }

    public static String libelle(String cle) { return LIBELLES.getOrDefault(cle, "Autre"); }

    /** Rang d'affichage (ordre de la légende). */
    public static int rang(String cle) {
        int i = 0;
        for (String k : LIBELLES.keySet()) { if (k.equals(cle)) return i; i++; }
        return i;
    }
}
