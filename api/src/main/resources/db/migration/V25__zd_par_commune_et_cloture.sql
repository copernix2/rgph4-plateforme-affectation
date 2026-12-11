-- Décision d'Oumar du 07/12/2026 (fil CARTO2027) :
-- 1) les ZD se composent à l'échelle de la commune : un découpage = une équipe + une commune + une version ; chaque ZD liste ses
--    îlots en code complet (code CSWeb de la pré-ZD + numéro d'îlot) et peut réunir des îlots de plusieurs pré-ZD de la commune ;
--    la proposition vient de la tablette du chef (ZD_DICT, statut 2) ou du web ;
-- 2) la clôture d'une pré-ZD est saisie par le chef (items RP_CLOT* de REF_PREZD) et remonte à la synchro.
ALTER TABLE decoupages
    ADD COLUMN IF NOT EXISTS equipe_id    bigint REFERENCES equipes(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS commune_code varchar(5),
    ADD COLUMN IF NOT EXISTS source       varchar(10) NOT NULL DEFAULT 'WEB' CHECK (source IN ('WEB','TABLETTE')),
    ADD COLUMN IF NOT EXISTS anomalies    varchar(2000);

-- découpages existants (par pré-ZD) : rattachés à la commune et à l'équipe de leur pré-ZD, îlots passés en code complet
UPDATE decoupages d SET commune_code = p.commune_code, equipe_id = p.equipe_id FROM pre_zd p WHERE p.code = d.pre_zd_code;
UPDATE decoupages SET commune_code = split_part(pre_zd_code, '_', 1) WHERE commune_code IS NULL;
UPDATE zd z SET ilots = ARRAY(SELECT replace(d.pre_zd_code, '_', '') || i FROM unnest(z.ilots) AS i)
  FROM decoupages d WHERE d.id = z.decoupage_id AND d.pre_zd_code IS NOT NULL;

ALTER TABLE decoupages ALTER COLUMN commune_code SET NOT NULL;
ALTER TABLE decoupages ALTER COLUMN pre_zd_code DROP NOT NULL;
ALTER TABLE decoupages DROP CONSTRAINT IF EXISTS decoupages_pre_zd_code_version_key;
CREATE INDEX IF NOT EXISTS idx_decoupages_commune ON decoupages (commune_code, equipe_id, version);

ALTER TABLE pre_zd
    ADD COLUMN IF NOT EXISTS cloturee        boolean NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS cloture_le      timestamptz,
    ADD COLUMN IF NOT EXISTS cloture_par     varchar(16),
    ADD COLUMN IF NOT EXISTS cloture_ilots   integer,
    ADD COLUMN IF NOT EXISTS cloture_ud      integer,
    ADD COLUMN IF NOT EXISTS cloture_menages integer;
