-- Carte de la commune déposée dans CSWeb (map/map_<commune>.mbtiles), suivie comme les autres fichiers cartographiques.
ALTER TABLE paquets_cartes DROP CONSTRAINT paquets_cartes_type_check;
ALTER TABLE paquets_cartes ADD CONSTRAINT paquets_cartes_type_check
    CHECK (type IN ('RASTER_PREZD','VECTEUR_COMMUNE','LIMITE_PREZD','LIMITE_ILOT','CARTE_COMMUNE'));
ALTER TABLE paquets_cartes DROP CONSTRAINT paquets_cartes_coherence_check;
ALTER TABLE paquets_cartes ADD CONSTRAINT paquets_cartes_coherence_check
    CHECK (((type IN ('VECTEUR_COMMUNE','CARTE_COMMUNE')) = (pre_zd_code IS NULL)) AND ((type = 'LIMITE_ILOT') = (ilot_numero IS NOT NULL)));

