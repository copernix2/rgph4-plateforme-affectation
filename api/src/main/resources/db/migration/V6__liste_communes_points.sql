-- Liste nationale des communes (labo SIG, CODE_COMMUNE_AVEC_MILIEU) : chef-lieu ou centroïde, nombre de fokontany et de ZD
-- prévues. Le point permet d'afficher toutes les communes sur la carte de situation avant l'arrivée de leurs contours ;
-- les points des districts et des régions en sont déduits (Amorcage.recalculerContoursSuperieurs).
ALTER TABLE communes  ADD COLUMN point geometry(Point, 4326), ADD COLUMN nb_fokontany integer, ADD COLUMN nb_zd_prevues integer;
ALTER TABLE districts ADD COLUMN point geometry(Point, 4326);
ALTER TABLE regions   ADD COLUMN point geometry(Point, 4326);

UPDATE communes  SET point = ST_PointOnSurface(geom) WHERE geom IS NOT NULL;
UPDATE districts d SET point = COALESCE(ST_PointOnSurface(d.geom), sub.p) FROM (
    SELECT district_code, ST_Centroid(ST_Collect(point)) AS p FROM communes WHERE point IS NOT NULL GROUP BY district_code) sub
WHERE sub.district_code = d.code;
UPDATE regions r SET point = COALESCE(ST_PointOnSurface(r.geom), sub.p) FROM (
    SELECT region_code, ST_Centroid(ST_Collect(point)) AS p FROM districts WHERE point IS NOT NULL GROUP BY region_code) sub
WHERE sub.region_code = r.code;
