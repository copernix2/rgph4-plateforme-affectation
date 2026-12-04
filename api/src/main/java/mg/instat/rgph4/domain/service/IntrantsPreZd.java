package mg.instat.rgph4.domain.service;

/**
 * Intrants cartographiques d'une pré-ZD pour la tablette : la carte (map), la limite (lim) et la limite de chacun de ses îlots.
 * Une commune a ses intrants complets quand elle a sa carte (map_ccccc.mbtiles), des pré-ZD, et que chacune les a tous.
 */
public final class IntrantsPreZd {
    private IntrantsPreZd() {}

    public static boolean complets(boolean carte, boolean limite, int nbIlots, int nbIlotsAvecGeometrie) {
        return carte && limite && nbIlots > 0 && nbIlotsAvecGeometrie >= nbIlots;
    }

    public static boolean communeComplete(boolean carteCommune, long nbPreZd, long nbPreZdCompletes) {
        return carteCommune && nbPreZd > 0 && nbPreZdCompletes >= nbPreZd;
    }
}
