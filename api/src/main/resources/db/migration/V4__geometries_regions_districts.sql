-- Contours des régions et des districts pour la carte en cascade, déduits des communes (ST_Union) ;
-- recalculés à chaque import de géométries communes (ServiceReferentiel).
ALTER TABLE regions   ADD COLUMN geom geometry(MultiPolygon, 4326);
ALTER TABLE districts ADD COLUMN geom geometry(MultiPolygon, 4326);
CREATE INDEX idx_regions_geom   ON regions   USING gist(geom);
CREATE INDEX idx_districts_geom ON districts USING gist(geom);

UPDATE districts d SET geom = sub.g FROM (
    SELECT district_code, ST_Multi(ST_Union(geom)) AS g FROM communes WHERE geom IS NOT NULL GROUP BY district_code) sub
WHERE sub.district_code = d.code;
UPDATE regions r SET geom = sub.g FROM (
    SELECT region_code, ST_Multi(ST_Union(geom)) AS g FROM districts WHERE geom IS NOT NULL GROUP BY region_code) sub
WHERE sub.region_code = r.code;
