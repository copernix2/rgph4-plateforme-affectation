-- carte_commune_fusion : ce que fait la fusion des cartes de pré-ZD (map_ccccc.mbtiles) quand une carte de commune a été déposée à la main.
--   garder    : la carte déposée à la main est conservée (défaut, décision du 09/12/2026) ;
--   remplacer : la fusion la remplace dès qu'une carte de pré-ZD plus récente est publiée.
INSERT INTO parametres (cle, valeur) VALUES ('carte_commune_fusion', 'garder') ON CONFLICT (cle) DO NOTHING;
