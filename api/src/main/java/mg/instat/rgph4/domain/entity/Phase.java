package mg.instat.rgph4.domain.entity;

/** Phase du chiffre Z des logins de tablette : sépare les données de formation de celles du terrain. */
public enum Phase {
    FORMATION(0, "Formation"), TERRAIN(1, "Terrain");

    public final int chiffre;
    public final String libelle;
    Phase(int chiffre, String libelle) { this.chiffre = chiffre; this.libelle = libelle; }

    public static Phase de(int chiffre) {
        for (Phase p : values()) if (p.chiffre == chiffre) return p;
        throw new IllegalArgumentException("Phase inconnue : " + chiffre + " (0 = formation, 1 = terrain)");
    }
}
