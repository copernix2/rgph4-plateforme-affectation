-- Suivi des limites envoyées dans les cas CSPro (14/12/2026) :
-- date de la dernière mise à jour de chaque limite (pré-ZD et îlot), posée par déclencheur quel que soit le chemin
-- (import SIG, référentiel, dépôt d'un GeoJSON), et îlot repris par la tablette (la plateforme n'écrase plus sa limite).
ALTER TABLE pre_zd ADD COLUMN IF NOT EXISTS limite_maj_le timestamptz;
ALTER TABLE ilots ADD COLUMN IF NOT EXISTS limite_maj_le timestamptz;
UPDATE pre_zd SET limite_maj_le = now() WHERE geom IS NOT NULL;
UPDATE ilots SET limite_maj_le = now() WHERE geom IS NOT NULL;

CREATE OR REPLACE FUNCTION marquer_limite_maj() RETURNS trigger AS $$
BEGIN
  IF TG_OP = 'INSERT' THEN
    IF NEW.geom IS NOT NULL THEN NEW.limite_maj_le := now(); END IF;
  ELSIF NEW.geom IS DISTINCT FROM OLD.geom THEN
    NEW.limite_maj_le := CASE WHEN NEW.geom IS NULL THEN NULL ELSE now() END;
  END IF;
  RETURN NEW;
END $$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS pre_zd_limite_maj ON pre_zd;
CREATE TRIGGER pre_zd_limite_maj BEFORE INSERT OR UPDATE OF geom ON pre_zd FOR EACH ROW EXECUTE FUNCTION marquer_limite_maj();
DROP TRIGGER IF EXISTS ilots_limite_maj ON ilots;
CREATE TRIGGER ilots_limite_maj BEFORE INSERT OR UPDATE OF geom ON ilots FOR EACH ROW EXECUTE FUNCTION marquer_limite_maj();

ALTER TABLE cas_csweb ADD COLUMN IF NOT EXISTS repris_par_tablette boolean NOT NULL DEFAULT false;
