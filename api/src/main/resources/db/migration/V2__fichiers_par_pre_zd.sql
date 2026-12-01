-- Fichiers par pré-ZD déposés dans CSWeb : carte raster (map/map_<code>.mbtiles), limite de la pré-ZD (lim/lim_<code>.geojson)
-- et limites des îlots (lim/ilot_<code>_<ilot>.geojson). Géométrie des îlots conservée pour les contrôles.
ALTER TABLE ilots ADD COLUMN geom geometry(MultiPolygon, 4326);
CREATE INDEX idx_ilots_geom ON ilots USING gist(geom);

ALTER TABLE paquets_cartes DROP CONSTRAINT paquets_cartes_type_check;
ALTER TABLE paquets_cartes ADD CONSTRAINT paquets_cartes_type_check
    CHECK (type IN ('RASTER_PREZD','VECTEUR_COMMUNE','LIMITE_PREZD','LIMITE_ILOT'));
ALTER TABLE paquets_cartes ADD COLUMN ilot_numero varchar(10);
ALTER TABLE paquets_cartes ALTER COLUMN nom_fichier TYPE varchar(120);
CREATE INDEX idx_paquets_pre_zd ON paquets_cartes(pre_zd_code, type, statut);
ALTER TABLE paquets_cartes DROP CONSTRAINT IF EXISTS paquets_cartes_check;
ALTER TABLE paquets_cartes ADD CONSTRAINT paquets_cartes_coherence_check
    CHECK (((type = 'VECTEUR_COMMUNE') = (pre_zd_code IS NULL)) AND ((type = 'LIMITE_ILOT') = (ilot_numero IS NOT NULL)));
