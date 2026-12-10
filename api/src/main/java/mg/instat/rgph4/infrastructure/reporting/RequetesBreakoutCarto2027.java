package mg.instat.rgph4.infrastructure.reporting;

/**
 * Requêtes de reporting sur les tables du breakout CSWeb Community de CARTO2027 refondue (PostgreSQL csweb_analytics),
 * écrites directement sur les tables (ud_level-1, ud_ud_p, loc_level-1, …) et non sur des vues : la redéclaration d'un
 * dictionnaire dans CSWeb régénère ses tables, et les vues ou droits posés à la main s'y perdaient (10/12/2026).
 * Même logique que deploy/sql/vues_breakout_carto2027.sql, qui reste utile pour une analyse à la main.
 * Toutes les colonnes du breakout sont du texte ; les identifiants portent des tirets ("level-1-id", "case-id").
 * Clés CSPro : UD_PREZD = commune (5) + pré-ZD (3) → « ccccc_ppp » ; UD_ILOT = LILOT (3) + EXT (2) → « lll » ou « lll-ee ».
 */
public final class RequetesBreakoutCarto2027 {

    private RequetesBreakoutCarto2027() {}

    /** Texte numérique CSPro (« 12 », « 12,5 », blanc) → numeric ou NULL. */
    static String num(String colonne) {
        return "(CASE WHEN " + colonne + " ~ '^\\s*-?[0-9]+([.,][0-9]+)?\\s*$' THEN replace(trim(" + colonne + "), ',', '.')::numeric END)";
    }

    /** Horodatage CSPro en secondes depuis 1970 (texte) → timestamptz ou NULL. */
    static String ts(String colonne) {
        return "(CASE WHEN " + colonne + " ~ '^\\s*[0-9]{9,10}\\s*$' THEN to_timestamp(trim(" + colonne + ")::bigint) END)";
    }

    private static final String PRE_ZD = "(CASE WHEN length(trim(u.ud_prezd)) = 8 THEN left(trim(u.ud_prezd), 5) || '_' || right(trim(u.ud_prezd), 3) ELSE trim(u.ud_prezd) END)";
    private static final String ILOT = "(CASE WHEN length(trim(u.ud_ilot)) = 5 AND right(trim(u.ud_ilot), 2) ~ '^0+$' THEN left(trim(u.ud_ilot), 3)"
            + " WHEN length(trim(u.ud_ilot)) = 5 THEN left(trim(u.ud_ilot), 3) || '-' || right(trim(u.ud_ilot), 2) ELSE trim(u.ud_ilot) END)";

    /** Une ligne par unité de dénombrement active (fiche non supprimée, cas non supprimé dans CSWeb). */
    static final String UNITES = "unites AS (SELECT "
            + "u.ud_equipe || u.ud_prezd || u.ud_ilot || u.ud_agent || u.ud_num AS cle, "
            + "left(u.ud_equipe, 1) AS phase, u.ud_equipe AS equipe, "
            + PRE_ZD + " AS pre_zd_code, " + ILOT + " AS ilot_numero, LOWER(trim(u.ud_agent)) AS agent_login, "
            + num("u.ud_num") + "::int AS numero, " + num("p.p00") + "::int AS type, "
            + num("p.p02") + " AS latitude, " + num("p.p03") + " AS longitude, " + num("p.p05") + "::int AS precision_gps, "
            + num("q.q01a") + "::int AS forme, " + num("q.q01b") + "::int AS etages, " + num("q.q02") + "::int AS occupation, "
            + num("m.meta_nb_men") + "::int AS nb_menages, " + num("m.meta_nb_pop") + "::int AS nb_personnes, "
            + num("m.meta_nb_loc") + "::int AS nb_locaux, "
            + "COALESCE(" + ts("m.meta_fin") + ", " + ts("m.meta_debut") + ") AS date_releve, "
            + "LOWER(trim(i.id21)) AS chef_login, NULLIF(trim(i.ud_codebati), '') AS code_bati "
            + "FROM public.\"ud_level-1\" u "
            + "LEFT JOIN public.ud_cases c ON c.id = u.\"case-id\" "
            + "LEFT JOIN public.ud_ud_p p ON p.\"level-1-id\" = u.\"level-1-id\" "
            + "LEFT JOIN public.ud_ud_q q ON q.\"level-1-id\" = u.\"level-1-id\" "
            + "LEFT JOIN public.ud_ud_meta m ON m.\"level-1-id\" = u.\"level-1-id\" "
            + "LEFT JOIN public.ud_ud_id i ON i.\"level-1-id\" = u.\"level-1-id\" "
            + "WHERE COALESCE(c.deleted::text, '0') NOT IN ('1', 'true', 't') AND COALESCE(trim(m.meta_suppr), '0') <> '1')";

    /** Locaux reçus (dictionnaire LOC, clé = clé UD + LO_LOCAL), hors locaux supprimés. */
    static final String LOCAUX = "locaux AS (SELECT "
            + "l.lo_equipe || l.lo_prezd || l.lo_ilot || l.lo_agent || l.lo_num AS cle_ud, "
            + num("l.lo_local") + "::int AS numero_local, "
            + "CASE " + num("r.l_type") + "::int WHEN 1 THEN 'habitation' WHEN 2 THEN 'infrastructure' WHEN 3 THEN 'non occupé' WHEN 4 THEN 'autre usage' END AS usage_local "
            + "FROM public.\"loc_level-1\" l "
            + "LEFT JOIN public.loc_cases c ON c.id = l.\"case-id\" "
            + "LEFT JOIN public.loc_loc_rec r ON r.\"level-1-id\" = l.\"level-1-id\" "
            + "LEFT JOIN public.loc_loc_meta m ON m.\"level-1-id\" = l.\"level-1-id\" "
            + "WHERE COALESCE(c.deleted::text, '0') NOT IN ('1', 'true', 't') AND COALESCE(trim(m.l_suppr), '0') <> '1')";

    /** Avancement par îlot et par agent : structures = unités de type 1 à 3 ; structures_hors_pre_zd non calculable ici (0). */
    public static final String AVANCEMENT_ILOT = "WITH " + UNITES + " SELECT v.pre_zd_code, v.ilot_numero, v.agent_login, "
            + "COUNT(*) FILTER (WHERE v.type IN (1, 2, 3)) AS structures, "
            + "COALESCE(SUM(v.nb_menages) FILTER (WHERE v.type IN (1, 2, 3)), 0) AS menages, "
            + "MAX(v.date_releve) AS derniere_maj, "
            + "COUNT(*) FILTER (WHERE v.type IN (1, 2, 3) AND (v.latitude IS NULL OR v.longitude IS NULL OR (v.latitude = 0 AND v.longitude = 0))) AS structures_sans_gps, "
            + "0::bigint AS structures_hors_pre_zd, "
            + "(SELECT COALESCE(SUM(n - 1), 0) FROM (SELECT COUNT(*) AS n FROM unites d WHERE d.pre_zd_code = v.pre_zd_code AND d.ilot_numero = v.ilot_numero "
            + "AND d.agent_login = v.agent_login AND d.code_bati IS NOT NULL AND d.type = 1 GROUP BY d.code_bati HAVING COUNT(*) > 1) x) AS doublons "
            + "FROM unites v GROUP BY v.pre_zd_code, v.ilot_numero, v.agent_login";

    /** Volumes par jour et par pré-ZD (rythme, date de fin projetée). */
    public static final String AVANCEMENT_JOUR = "WITH " + UNITES + " SELECT v.pre_zd_code, v.date_releve::date AS jour, "
            + "COUNT(*) FILTER (WHERE v.type IN (1, 2, 3)) AS structures, "
            + "COALESCE(SUM(v.nb_menages) FILTER (WHERE v.type IN (1, 2, 3)), 0) AS menages "
            + "FROM unites v WHERE v.date_releve IS NOT NULL GROUP BY v.pre_zd_code, v.date_releve::date";

    /** Concessions d'une pré-ZD (paramètre 1 = pre_zd_code). nb_locaux = META_NB_LOC de la fiche UD, sinon les locaux reçus. */
    public static final String CONCESSIONS = "WITH " + UNITES + ", " + LOCAUX + " SELECT v.cle, v.pre_zd_code, v.ilot_numero, v.numero, v.type, "
            + "v.latitude, v.longitude, v.precision_gps, v.forme, v.etages, v.occupation, "
            + "(SELECT string_agg(l.usage_local, ' ; ' ORDER BY l.numero_local) FROM locaux l WHERE l.cle_ud = v.cle) AS usage_local, "
            + "COALESCE(v.nb_locaux, (SELECT COUNT(*)::int FROM locaux l WHERE l.cle_ud = v.cle)) AS nb_locaux, "
            + "v.nb_menages, v.nb_personnes, v.agent_login, v.chef_login, v.date_releve "
            + "FROM unites v WHERE v.pre_zd_code = ? ORDER BY v.ilot_numero, v.numero";
}
