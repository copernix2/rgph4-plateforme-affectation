# Carte de la commune pour la composition des ZD : essai sur 11105 et 11614 (09/12/2026)

Paramètre `carte_commune_mode` (CARTO2027, modules/global_set.apc) :
- 1 = carte de la commune fournie par le serveur (`map/map_<commune5>.mbtiles`), produite par
  `fusionner_mbtiles_commune.py` à partir des MBTiles des pré-ZD ;
- 2 = mosaïque à l'affichage des MBTiles des pré-ZD présentes sur la tablette (`mosaique_mbtiles.js`).

| Commune | Pré-ZD | Taille des pré-ZD | Fichier fusionné | Tuiles | Durée fusion |
|---|---|---|---|---|---|
| 11105 | 15 | 29,5 Mo | 16,9 Mo | 1 173 | 0,2 s |
| 11614 | 15 | 446,8 Mo | 253,3 Mo | 17 640 | 2,2 s |

Captures (aperçu Chrome, lecture tuile par tuile comme CS.Sqlite) : `mode<1|2>_<commune>_commune.jpg`
(toute la commune) et `mode<1|2>_<commune>_limite.jpg` (zoom 18 sur une limite entre pré-ZD).
Mode 1 et mode 2 donnent la même image au zoom 18 (seul le bouton « Pyramides » du mode 1 diffère).

    python fusionner_mbtiles_commune.py <dossier des MBTiles des pré-ZD> <dossier de sortie> [commune5 ...]
