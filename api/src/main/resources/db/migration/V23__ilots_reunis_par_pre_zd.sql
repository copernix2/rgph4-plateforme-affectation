-- Un seul fichier lim/ilots_<pré-ZD>.geojson réunissant tous les îlots de la pré-ZD (décision du 06/12/2026) : la tablette
-- le télécharge en une fois au lieu d'un fichier par îlot. Suivi comme les autres fichiers (version, empreintes, dépôt CSWeb).
ALTER TABLE paquets_cartes DROP CONSTRAINT paquets_cartes_type_check;
ALTER TABLE paquets_cartes ADD CONSTRAINT paquets_cartes_type_check
    CHECK (type IN ('RASTER_PREZD','VECTEUR_COMMUNE','LIMITE_PREZD','LIMITE_ILOT','LIMITE_ILOTS_PREZD','CARTE_COMMUNE','LIMITE_ZD'));
