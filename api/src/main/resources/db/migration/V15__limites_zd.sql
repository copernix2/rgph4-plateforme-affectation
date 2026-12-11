-- Limites des ZD validées renvoyées vers les tablettes (sprint G12) : un fichier lim/zd_<pré-ZD>_<ZD>.geojson par ZD validée,
-- suivi comme les autres fichiers (version, empreintes, dépôt CSWeb). La colonne ilot_numero porte le numéro de la ZD.
ALTER TABLE paquets_cartes DROP CONSTRAINT paquets_cartes_type_check;
ALTER TABLE paquets_cartes ADD CONSTRAINT paquets_cartes_type_check
    CHECK (type IN ('RASTER_PREZD','VECTEUR_COMMUNE','LIMITE_PREZD','LIMITE_ILOT','CARTE_COMMUNE','LIMITE_ZD'));
ALTER TABLE paquets_cartes DROP CONSTRAINT paquets_cartes_coherence_check;
ALTER TABLE paquets_cartes ADD CONSTRAINT paquets_cartes_coherence_check
    CHECK (((type IN ('VECTEUR_COMMUNE','CARTE_COMMUNE')) = (pre_zd_code IS NULL)) AND ((type IN ('LIMITE_ILOT','LIMITE_ZD')) = (ilot_numero IS NOT NULL)));
