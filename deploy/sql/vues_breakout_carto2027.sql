-- Vues de reporting lues par la plateforme dans la base de breakout CSWeb (PostgreSQL csweb_analytics),
-- pour le dictionnaire UD de CARTO2027 refondue (04/12/2026). Breakout CSWeb Community : toutes les tables sont dans
-- le schéma public, préfixées par le nom du dictionnaire en minuscules (ud_level-1, ud_ud_p, …), les colonnes
-- d'identifiant portent des tirets ("level-1-id", "case-id") et toutes les variables sont du texte.
-- FACULTATIF depuis le 10/12/2026 : la plateforme interroge les tables directement (RequetesBreakoutCarto2027, même logique) ;
-- ce script sert à l'analyse à la main. Rejouable (CREATE OR REPLACE) ; il exige que les tables UD et LOC existent.
--   docker compose exec -T postgres psql -U csweb_analytics -d csweb_analytics -v ON_ERROR_STOP=1 -f - < vues_breakout_carto2027.sql
-- Clés CSPro : UD_PREZD = commune (5) + pré-ZD (3) → pre_zd_code plateforme « ccccc_ppp » ; UD_ILOT = LILOT (3) + EXT (2)
-- → numéro d'îlot plateforme « lll » ou « lll-ee » si l'extension n'est pas 00 (CodesSig.numeroIlot).

CREATE OR REPLACE FUNCTION public.rgph4_num(t text) RETURNS numeric LANGUAGE sql IMMUTABLE AS $$
  SELECT CASE WHEN t ~ '^\s*-?[0-9]+([.,][0-9]+)?\s*$' THEN replace(trim(t), ',', '.')::numeric END
$$;

CREATE OR REPLACE FUNCTION public.rgph4_ts(t text) RETURNS timestamptz LANGUAGE sql IMMUTABLE AS $$
  SELECT CASE WHEN t ~ '^\s*[0-9]{9,10}\s*$' THEN to_timestamp(trim(t)::bigint) END
$$;

CREATE OR REPLACE FUNCTION public.rgph4_pre_zd(prezd text) RETURNS text LANGUAGE sql IMMUTABLE AS $$
  SELECT CASE WHEN length(trim(prezd)) = 8 THEN left(trim(prezd), 5) || '_' || right(trim(prezd), 3) ELSE trim(prezd) END
$$;

CREATE OR REPLACE FUNCTION public.rgph4_ilot(ilot text) RETURNS text LANGUAGE sql IMMUTABLE AS $$
  SELECT CASE WHEN length(trim(ilot)) = 5 AND right(trim(ilot), 2) ~ '^0+$' THEN left(trim(ilot), 3)
              WHEN length(trim(ilot)) = 5 THEN left(trim(ilot), 3) || '-' || right(trim(ilot), 2)
              ELSE trim(ilot) END
$$;

-- Une ligne par unité de dénombrement active (fiche non supprimée, cas non supprimé dans CSWeb).
CREATE OR REPLACE VIEW public.v_unites_ud AS
SELECT u."level-1-id"                                   AS lid,
       u.ud_equipe || u.ud_prezd || u.ud_ilot || u.ud_agent || u.ud_num AS cle,
       left(u.ud_equipe, 1)                             AS phase,   -- UD_EQUIPE = ZXXX (phase + numéro) depuis le 06/12/2026, plus d'item UD_PHASE
       u.ud_equipe                                      AS equipe,
       rgph4_pre_zd(u.ud_prezd)                         AS pre_zd_code,
       rgph4_ilot(u.ud_ilot)                            AS ilot_numero,
       LOWER(trim(u.ud_agent))                          AS agent_login,
       rgph4_num(u.ud_num)::int                         AS numero,
       rgph4_num(p.p00)::int                            AS type,
       rgph4_num(p.p02)                                 AS latitude,
       rgph4_num(p.p03)                                 AS longitude,
       rgph4_num(p.p05)::int                            AS precision_gps,
       rgph4_num(q.q01a)::int                           AS forme,
       rgph4_num(q.q01b)::int                           AS etages,
       rgph4_num(q.q02)::int                            AS occupation,
       rgph4_num(m.meta_nb_men)::int                    AS nb_menages,
       rgph4_num(m.meta_nb_pop)::int                    AS nb_personnes,
       rgph4_num(m.meta_nb_in)::int                     AS nb_infrastructures,
       rgph4_num(m.meta_statut)::int                    AS statut_fiche,
       rgph4_num(m.meta_nb_loc)::int                    AS nb_locaux,
       COALESCE(rgph4_ts(m.meta_fin), rgph4_ts(m.meta_debut)) AS date_releve,
       LOWER(trim(i.id21))                              AS chef_login,
       NULLIF(trim(i.ud_codebati), '')                  AS code_bati
FROM public."ud_level-1" u
LEFT JOIN public.ud_cases c   ON c.id = u."case-id"
LEFT JOIN public.ud_ud_p p    ON p."level-1-id" = u."level-1-id"
LEFT JOIN public.ud_ud_q q    ON q."level-1-id" = u."level-1-id"
LEFT JOIN public.ud_ud_meta m ON m."level-1-id" = u."level-1-id"
LEFT JOIN public.ud_ud_id i   ON i."level-1-id" = u."level-1-id"
WHERE COALESCE(c.deleted::text, '0') NOT IN ('1', 'true', 't')
  AND COALESCE(trim(m.meta_suppr), '0') <> '1';

-- Avancement par îlot et par agent (menu Avancement, Contrôles). structures = unités de type 1 à 3 ;
-- structures_hors_pre_zd n'est pas calculable ici (pas de géométrie dans le breakout) : 0.
CREATE OR REPLACE VIEW public.v_avancement_ilot AS
SELECT v.pre_zd_code,
       v.ilot_numero,
       v.agent_login,
       MIN(v.phase)                                                   AS phase,
       MIN(v.equipe)                                                  AS equipe,
       COUNT(*) FILTER (WHERE v.type IN (1, 2, 3))                    AS structures,
       COALESCE(SUM(v.nb_menages) FILTER (WHERE v.type IN (1, 2, 3)), 0) AS menages,
       MAX(v.date_releve)                                             AS derniere_maj,
       COUNT(*) FILTER (WHERE v.type IN (1, 2, 3) AND (v.latitude IS NULL OR v.longitude IS NULL OR (v.latitude = 0 AND v.longitude = 0))) AS structures_sans_gps,
       0::bigint                                                      AS structures_hors_pre_zd,
       (SELECT COALESCE(SUM(n - 1), 0) FROM (SELECT COUNT(*) AS n FROM public.v_unites_ud d
                                              WHERE d.pre_zd_code = v.pre_zd_code AND d.ilot_numero = v.ilot_numero AND d.agent_login = v.agent_login
                                                AND d.code_bati IS NOT NULL AND d.type = 1 GROUP BY d.code_bati HAVING COUNT(*) > 1) x) AS doublons
FROM public.v_unites_ud v
GROUP BY v.pre_zd_code, v.ilot_numero, v.agent_login;

-- Volumes par jour et par pré-ZD (rythme, date de fin projetée).
CREATE OR REPLACE VIEW public.v_avancement_jour AS
SELECT v.pre_zd_code,
       v.date_releve::date                                            AS jour,
       COUNT(*) FILTER (WHERE v.type IN (1, 2, 3))                    AS structures,
       COALESCE(SUM(v.nb_menages) FILTER (WHERE v.type IN (1, 2, 3)), 0) AS menages
FROM public.v_unites_ud v
WHERE v.date_releve IS NOT NULL
GROUP BY v.pre_zd_code, v.date_releve::date;

-- Locaux d'une unité (collecte en trois fiches depuis le 09/12/2026 : dictionnaire LOC, clé = clé UD + LO_LOCAL ; plus de tableau
-- UD_LOCAL dans UD). Le breakout de LOC_DICT doit exister (php bin/console csweb:process-cases-by-dict LOC_DICT).
CREATE OR REPLACE VIEW public.v_locaux_ud AS
SELECT l.lo_equipe || l.lo_prezd || l.lo_ilot || l.lo_agent || l.lo_num AS cle_ud,
       rgph4_num(l.lo_local)::int                                        AS numero_local,
       rgph4_num(r.l_type)::int                                          AS type_local,
       CASE rgph4_num(r.l_type)::int WHEN 1 THEN 'habitation' WHEN 2 THEN 'infrastructure' WHEN 3 THEN 'non occupé' WHEN 4 THEN 'autre usage' END AS usage_local,
       rgph4_num(m.l_nb_men)::int                                        AS nb_menages,
       rgph4_num(m.l_nb_pop)::int                                        AS nb_personnes
FROM public."loc_level-1" l
LEFT JOIN public.loc_cases c    ON c.id = l."case-id"
LEFT JOIN public.loc_loc_rec r  ON r."level-1-id" = l."level-1-id"
LEFT JOIN public.loc_loc_meta m ON m."level-1-id" = l."level-1-id"
WHERE COALESCE(c.deleted::text, '0') NOT IN ('1', 'true', 't')
  AND COALESCE(trim(m.l_suppr), '0') <> '1';

-- Concessions d'une pré-ZD (carte de situation, fiche d'une unité). nb_locaux = META_NB_LOC de la fiche UD, sinon les locaux reçus.
CREATE OR REPLACE VIEW public.v_concessions AS
SELECT v.cle, v.pre_zd_code, v.ilot_numero, v.numero, v.type, v.latitude, v.longitude, v.precision_gps,
       v.forme, v.etages, v.occupation,
       (SELECT string_agg(l.usage_local, ' ; ' ORDER BY l.numero_local) FROM public.v_locaux_ud l WHERE l.cle_ud = v.cle) AS usage_local,
       COALESCE(v.nb_locaux, (SELECT COUNT(*)::int FROM public.v_locaux_ud l WHERE l.cle_ud = v.cle))                  AS nb_locaux,
       v.nb_menages, v.nb_personnes, v.agent_login, v.chef_login, v.date_releve, v.phase, v.equipe, v.code_bati
FROM public.v_unites_ud v;

GRANT USAGE ON SCHEMA public TO lecture_rgph4;
GRANT SELECT ON public.v_unites_ud, public.v_locaux_ud, public.v_avancement_ilot, public.v_avancement_jour, public.v_concessions TO lecture_rgph4;
