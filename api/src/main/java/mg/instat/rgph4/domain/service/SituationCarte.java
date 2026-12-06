package mg.instat.rgph4.domain.service;

/**
 * Situation d'une unité territoriale sur la carte en cascade, déduite de ses pré-ZD :
 * SANS_DECOUPAGE (aucune pré-ZD chargée), NON_AFFECTEE (aucune pré-ZD affectée), PARTIELLE (une partie seulement des pré-ZD affectée, aucune donnée
 * terrain ; demande d'Oumar du 06/12/2026), AFFECTEE (toutes affectées, aucune donnée terrain), EN_COURS (données reçues ou îlots en cours),
 * TERMINEE (toutes les pré-ZD validées ou tous les îlots terminés). Dès que des données arrivent, l'avancement prime sur l'affectation partielle.
 */
public final class SituationCarte {
    private SituationCarte() {}

    public static final String SANS_DECOUPAGE = "SANS_DECOUPAGE", NON_AFFECTEE = "NON_AFFECTEE", PARTIELLE = "PARTIELLE", AFFECTEE = "AFFECTEE", EN_COURS = "EN_COURS", TERMINEE = "TERMINEE";

    public static String de(long nbPreZd, long preZdAffectees, long preZdTerminees, long ilotsTermines, long structures) {
        if (nbPreZd == 0) return SANS_DECOUPAGE;
        if (preZdAffectees == 0) return NON_AFFECTEE;
        if (preZdTerminees >= nbPreZd) return TERMINEE;
        if (ilotsTermines > 0 || structures > 0 || preZdTerminees > 0) return EN_COURS;
        return preZdAffectees < nbPreZd ? PARTIELLE : AFFECTEE;
    }

    /** Taux d'avancement en % : part des îlots terminés, à défaut part des pré-ZD validées. */
    /** Part des pré-ZD ayant reçu des données (en cours ou terminées), en % ; 0 sans pré-ZD (choroplèthe, sprint G8). */
    public static double tauxDonnees(long nbPreZd, long preZdEnCours, long preZdTerminees) {
        return nbPreZd <= 0 ? 0 : Math.round(1000.0 * (preZdEnCours + preZdTerminees) / nbPreZd) / 10.0;
    }

    public static double taux(long nbIlots, long ilotsTermines, long nbPreZd, long preZdTerminees) {
        if (nbIlots > 0) return Math.round(1000.0 * ilotsTermines / nbIlots) / 10.0;
        if (nbPreZd > 0) return Math.round(1000.0 * preZdTerminees / nbPreZd) / 10.0;
        return 0;
    }
}
