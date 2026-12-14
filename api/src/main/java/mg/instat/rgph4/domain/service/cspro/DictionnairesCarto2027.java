package mg.instat.rgph4.domain.service.cspro;

import java.util.*;

/**
 * Les dictionnaires de CARTO2027 que la plateforme alimente dans CSWeb (décision d'Oumar du 05/12/2026 : plus de manifeste,
 * tout ce qui va vers la tablette passe par les dictionnaires synchronisés avec l'univers ZXXX) :
 *  - REF_PREZD_DICT : une pré-ZD affectée à une équipe (clé phase + équipe + pré-ZD) ; RP_STATUT 1 affectée, 9 retirée ; synchronisé dans
 *    les deux sens depuis le 07/12 : les items de clôture RP_CLOT* du chef sont conservés quand la plateforme réécrit le cas ;
 *  - BATI_DICT : bâtis du labo d'une pré-ZD affectée (clé … + îlot + numéro) ; depuis le 09/12 la tablette peut déplacer un bâti
 *    (BT_DEPLACE = 1, BT_DEPL_M cumulé, BT_LAT/BT_LON remplacés) : la plateforme ne réécrit alors plus la position ;
 *  - AFFECT_DICT : lots d'îlots confiés aux agents depuis le bureau (clé … + îlot) ;
 *  - EQUIPE_TERRAIN_DICT : la liste des chefs et agents (clé = login), reçue en entier par toutes les tablettes ;
 *  - COM_DICT (cahier commune, demande d'Oumar du 06/12) : posé à l'affectation d'une commune (clé phase + équipe + commune) ;
 *    la plateforme ne rédige que ses items de COM1 (libellés, population projetée), le chef remplit le reste sur la tablette :
 *    à chaque écriture le cas est relu dans CSWeb et seules les positions de ces items sont réécrites ; jamais supprimé ;
 *  - ILOT_DICT (refonte des limites, décision d'Oumar du 14/12/2026 : plus de fichiers GeoJSON) : la plateforme crée le cas de chaque
 *    îlot avec sa limite d'origine (enregistrement IL_GEO, IL_GEO_SRC = 1) et ne réécrit que la limite tant que la tablette n'a pas
 *    validé l'îlot (IL_VALID = 0 et IL_GEO_SRC différent de 2) ; ensuite elle n'y touche plus ; jamais supprimé. La limite de la
 *    pré-ZD voyage de la même façon dans REF_PREZD (enregistrement RP_LIM, entièrement rédigé par la plateforme).
 */
public record DictionnairesCarto2027(Map<String, DispositionCspro> dispositions, Map<String, String> sources) {

    public static final String REF_PREZD = "REF_PREZD_DICT";
    public static final String BATI = "BATI_DICT";
    public static final String AFFECT = "AFFECT_DICT";
    public static final String EQUIPE_TERRAIN = "EQUIPE_TERRAIN_DICT";
    public static final String COMMUNE = "COM_DICT";
    public static final String ILOT = "ILOT_DICT";
    /** Plafond d'occurrences des sommets d'une limite (IL_GEO d'un îlot, RP_LIM d'une pré-ZD), accord d'Oumar du 14/12/2026. */
    public static final int SOMMETS_MAX = 2000;

    /** Items rédigés par la plateforme dans un dictionnaire partagé avec la tablette (tout le reste du cas est conservé). Depuis le
     *  07/12/2026 tous les dictionnaires sont synchronisés dans les deux sens : chacun est donc partagé.
     *  COM_DICT : libellés région/district/commune de COM1 et population projetée (liste à confirmer avec le .dcf final de CARTO2027). */
    private static final Map<String, Set<String>> ITEMS_PLATEFORME = Map.of(
            COMMUNE, Set.of("LCOM11", "IDREG", "LCOM12", "IDDIS", "LCOM13", "IDCOM", "LCOM14", "COM_POP_PROJ", "COM22A", "IDFKT26", "COM22B"),
            // décision d'Oumar du 07/12/2026 : toutes les synchros de CARTO2027 en BOTH ; la plateforme ne réécrit que ses items
            // (contrôle AF_CTRL*, annulation AF_ANNUL* et items de connexion de la tablette conservés)
            AFFECT, Set.of("AF_UUID", "AF_AGENT", "AF_ACTIF", "AF_PAR", "AF_DATE", "AF_SOURCE"),
            EQUIPE_TERRAIN, Set.of("CX101", "CX102", "CX105", "CX106", "CX107C", "CX108"),
            BATI, Set.of("BT_LAT", "BT_LON", "BT_SOURCE"),
            // 14/12/2026 : limite d'origine de l'îlot ; le reste du cas (validation, statut, fokontany, localité…) est à la tablette
            ILOT, Set.of("IL_GEO_SRC", "ILG_POLY", "ILG_ANNEAU", "ILG_LON", "ILG_LAT"));

    public DictionnairesCarto2027(DispositionCspro refPrezd, DispositionCspro bati, DispositionCspro affect, DispositionCspro equipeTerrain) {
        this(ordonnes(refPrezd, bati, affect, equipeTerrain), Map.of());
    }

    public DictionnairesCarto2027(DispositionCspro refPrezd, DispositionCspro bati, DispositionCspro affect, DispositionCspro equipeTerrain, Map<String, String> sources) {
        this(ordonnes(refPrezd, bati, affect, equipeTerrain), sources);
    }

    private static Map<String, DispositionCspro> ordonnes(DispositionCspro... d) {
        Map<String, DispositionCspro> m = new LinkedHashMap<>();
        for (DispositionCspro x : d) if (x != null) m.put(x.nom(), x);
        return m;
    }

    public DispositionCspro refPrezd() { return disposition(REF_PREZD); }
    public DispositionCspro bati() { return disposition(BATI); }
    public DispositionCspro affect() { return disposition(AFFECT); }
    public DispositionCspro equipeTerrain() { return disposition(EQUIPE_TERRAIN); }
    /** Les limites d'îlots ne partent dans CSWeb que si le .dcf ILOT (avec IL_GEO) est embarqué. */
    public Optional<DispositionCspro> ilot() {
        DispositionCspro d = dispositions.get(ILOT);
        return d != null && d.aItem("ILG_LON") ? Optional.of(d) : Optional.empty();
    }

    /**
     * Îlot que la tablette a pris en main (contrat du 14/12/2026 avec CARTO2027) : validé (IL_VALID différent de 0) ou limite validée
     * sur la tablette (IL_GEO_SRC = 2). La plateforme ne touche alors plus jamais au cas.
     */
    public static boolean ilotPrisEnMainParLaTablette(String texteDistant) {
        if (texteDistant == null || !DispositionCspro.estJson(texteDistant)) return false;
        try {
            com.fasterxml.jackson.databind.JsonNode n = new com.fasterxml.jackson.databind.ObjectMapper().readTree(texteDistant);
            com.fasterxml.jackson.databind.JsonNode rec = null;
            for (java.util.Iterator<String> it = n.fieldNames(); it.hasNext(); ) {
                com.fasterxml.jackson.databind.JsonNode e = n.get(it.next());
                if (e.has("IL_VALID") || e.has("IL_GEO_SRC")) { rec = e; break; }
            }
            if (rec == null) return false;
            return rec.path("IL_VALID").asInt(0) != 0 || rec.path("IL_GEO_SRC").asInt(0) == 2;
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) { return false; }
    }

    /** Le cahier commune n'est alimenté que si son .dcf est embarqué. */
    public Optional<DispositionCspro> commune() { return Optional.ofNullable(dispositions.get(COMMUNE)); }

    /** Texte du .dcf embarqué, pour déclarer le dictionnaire dans CSWeb ; vide si la copie n'est pas chargée. */
    public Optional<String> source(String nom) { return Optional.ofNullable(sources.get(nom)); }

    public DispositionCspro disposition(String nom) {
        DispositionCspro d = dispositions.get(nom);
        if (d == null) throw new IllegalArgumentException("Dictionnaire inconnu : " + nom);
        return d;
    }

    /** Enregistrements pré-remplis par la plateforme et complétés par le chef (décision du 07/12/2026 : COM2 du cahier commune reçoit
     *  les fokontany de la commune), avec l'item qui identifie une occurrence : voir {@link DispositionCspro#fusionner(String, String, Set, Map)}. */
    private static final Map<String, Map<String, String>> OCCURRENCES_PRE_REMPLIES = Map.of(COMMUNE, Map.of("COM2", "COM22A"));

    public Map<String, String> clesOccurrences(String nom) { return OCCURRENCES_PRE_REMPLIES.getOrDefault(nom, Map.of()); }

    /** Items que la tablette rédige dans un dictionnaire que la plateforme rédige pour le reste (décision du 07/12/2026 : la clôture de la
     *  pré-ZD est saisie par le chef dans REF_PREZD, synchronisé dans les deux sens) : la plateforme ne les écrase jamais. */
    public static final Map<String, Set<String>> ITEMS_TABLETTE = Map.of(REF_PREZD,
            Set.of("RP_CLOTURE", "RP_CLOT_DATE", "RP_CLOT_PAR", "RP_CLOT_ILOTS", "RP_CLOT_UD", "RP_CLOT_MEN"));

    /** Items du bâti réécrits par la plateforme quand la tablette l'a déplacé (BT_DEPLACE = 1) : la position déplacée lui reste. */
    private static final Set<String> BATI_DEPLACE = Set.of("BT_SOURCE");

    /**
     * Items que la plateforme réécrit dans un cas qui existe déjà dans CSWeb, d'après le texte du cas distant : comme
     * {@link #itemsPlateforme(String)}, sauf pour un bâti que la tablette a déplacé (BT_REC.BT_DEPLACE = 1), dont BT_LAT et
     * BT_LON ne sont plus réécrits.
     */
    public Optional<Set<String>> itemsPlateforme(String nom, String texteDistant) {
        if (BATI.equals(nom) && texteDistant != null && DispositionCspro.estJson(texteDistant)) {
            try {
                com.fasterxml.jackson.databind.JsonNode n = new com.fasterxml.jackson.databind.ObjectMapper().readTree(texteDistant);
                if (n.path("BT_REC").path("BT_DEPLACE").asInt(0) == 1) return Optional.of(BATI_DEPLACE);
            } catch (com.fasterxml.jackson.core.JsonProcessingException e) { /* texte illisible : règle générale */ }
        }
        return itemsPlateforme(nom);
    }

    /** Items que la plateforme rédige seule dans ce dictionnaire partagé ; vide si elle rédige le cas entier. */
    public Optional<Set<String>> itemsPlateforme(String nom) {
        if (ITEMS_PLATEFORME.containsKey(nom)) return Optional.of(ITEMS_PLATEFORME.get(nom));
        Set<String> tablette = ITEMS_TABLETTE.get(nom);
        DispositionCspro d = dispositions.get(nom);
        if (tablette == null || d == null || tablette.stream().noneMatch(d::aItem)) return Optional.empty(); // .dcf antérieur : cas entier
        Set<String> p = new LinkedHashSet<>();
        d.enregistrements().forEach(e -> e.items().forEach(i -> { if (!tablette.contains(i.nom())) p.add(i.nom()); }));
        return Optional.of(p);
    }
}
