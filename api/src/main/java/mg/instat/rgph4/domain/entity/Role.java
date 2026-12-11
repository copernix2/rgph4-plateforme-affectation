package mg.instat.rgph4.domain.entity;

public enum Role {
    /** Web : ADMIN, SUPERVISEUR_NATIONAL, SUPERVISEUR_REGIONAL, SUPERVISEUR_DEPARTEMENTAL (district), GEOMATICIEN (cartes).
     *  Tablette (compte CSWeb) : CONTROLEUR, CHEF_EQUIPE, AGENT. */
    ADMIN, SUPERVISEUR_NATIONAL, SUPERVISEUR_REGIONAL, SUPERVISEUR_DEPARTEMENTAL, CONTROLEUR, CHEF_EQUIPE, AGENT,
    /** Géomaticien : seul, avec l'administrateur, à déposer les cartes, dossiers SIG et pré-ZD (demande du 03/12/2026). */
    GEOMATICIEN
}
