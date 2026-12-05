package mg.instat.rgph4.domain.service.cspro;

/**
 * Les dictionnaires de CARTO2027 que la plateforme alimente dans CSWeb (décision d'Oumar du 05/12/2026 : plus de manifeste,
 * tout ce qui va vers la tablette passe par les dictionnaires synchronisés avec l'univers ZXXX) :
 *  - REF_PREZD_DICT : une pré-ZD affectée à une équipe (clé phase + équipe + pré-ZD) ; RP_STATUT 1 affectée, 9 retirée ;
 *  - BATI_DICT : bâtis du labo d'une pré-ZD affectée (clé … + îlot + numéro) ;
 *  - AFFECT_DICT : lots d'îlots confiés aux agents depuis le bureau (clé … + îlot) ;
 *  - EQUIPE_TERRAIN_DICT : la liste des chefs et agents (clé = login), reçue en entier par toutes les tablettes.
 */
public record DictionnairesCarto2027(DispositionCspro refPrezd, DispositionCspro bati, DispositionCspro affect, DispositionCspro equipeTerrain,
                                     java.util.Map<String, String> sources) {

    public DictionnairesCarto2027(DispositionCspro refPrezd, DispositionCspro bati, DispositionCspro affect, DispositionCspro equipeTerrain) {
        this(refPrezd, bati, affect, equipeTerrain, java.util.Map.of());
    }

    /** Texte du .dcf embarqué, pour déclarer le dictionnaire dans CSWeb ; vide si la copie n'est pas chargée. */
    public java.util.Optional<String> source(String nom) { return java.util.Optional.ofNullable(sources.get(nom)); }

    public static final String REF_PREZD = "REF_PREZD_DICT";
    public static final String BATI = "BATI_DICT";
    public static final String AFFECT = "AFFECT_DICT";
    public static final String EQUIPE_TERRAIN = "EQUIPE_TERRAIN_DICT";

    public DispositionCspro disposition(String nom) {
        return switch (nom) {
            case REF_PREZD -> refPrezd;
            case BATI -> bati;
            case AFFECT -> affect;
            case EQUIPE_TERRAIN -> equipeTerrain;
            default -> throw new IllegalArgumentException("Dictionnaire inconnu : " + nom);
        };
    }
}
