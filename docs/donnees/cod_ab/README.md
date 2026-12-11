# Limites administratives COD-AB de Madagascar (HDX)

Source : [Madagascar - Subnational Administrative Boundaries (COD-AB)](https://data.humdata.org/dataset/cod-ab-mdg), OCHA / BNGRC,
version v01 (limites de 2009, valides depuis le 2018-08-10), licence CC BY-IGO. Niveaux : 24 régions, 120 districts, 1 645 communes,
17 465 fokontany. Fichiers d'origine téléchargés le 2026-12-04 sur le PC d'Oumar (`D:\madagascar\cod_ab_hdx\`).

## Ce que la plateforme embarque

`api/src/main/resources/referentiel/communes_cod_ab.geojson` : contours des communes, simplifiés (tolérance 0,0005°, topologie
conservée), avec pour chaque entité la propriété `code` = **code INSTAT de la commune** (celui de la liste nationale
`communes_madagascar.csv`), `nom`, `pcode` (P-code COD-AB) et `nom_cod_ab`. Chargé automatiquement au premier démarrage
(`AmorcageReferentiel`) ou importable à la main : Référentiel → *Géométries des communes*. Les contours des districts et des
régions sont la fusion des contours de leurs communes.

## Rapprochement COD-AB ↔ codes INSTAT

Les P-codes HDX ne reprennent pas la codification INSTAT (ex. district Antananarivo Avaradrano : `MG11102` pour INSTAT `116`).
Le rapprochement est fait par nom normalisé (`rapprocher_cod_ab.py`, à lancer dans un dossier contenant
`communes_madagascar.csv` et `admin3_attributs.csv`) :

1. région par nom (Fitovinany `23` ↔ `MG27`, Diana `61` ↔ `MG71`, Sava `62` ↔ `MG72` ; la région COD-AB « Ambatosoa » `MG34`
   correspond aux districts de Maroantsetra et Mananara-Avaratra, rattachés à Analanjirofo `32` chez l'INSTAT) ;
2. district par nom dans la région, sinon dans tout le pays (114 districts sur 115 ; Antananarivo Renivohitra `111` n'existe pas
   dans COD-AB, où les six arrondissements sont des districts) ;
3. commune par nom exact puis approché dans le district, sinon dans la région ; les six arrondissements sont rapprochés directement.

Résultat (`rapprochement.csv`, colonne `mode` : exact / proche / NON APPARIEE) : **1 633 communes INSTAT sur 1 727 ont un contour**,
dont 21 par rapprochement approché à relire. **94 communes restent sans contour** (`non_appariees.csv`) : pour l'essentiel des
communes créées après 2009, absentes de COD-AB (l'INSTAT en compte 82 de plus), et 12 entités COD-AB non rapprochées
(Ivato Aéroport, Ivato Firaisana, Androhibe, Namorona, Nosy Ambositra, …). Ces communes restent positionnées par le point de la
liste nationale ; un contour pourra leur être donné par le dossier SIG de la commune.

Pour refaire le travail : télécharger `mdg_admin_boundaries.shp.zip`, exporter `mdg_admin3` en CSV d'attributs (`admin3_attributs.csv`)
et en GeoJSON simplifié (`admin3_simplifie.geojson`), lancer `python3 rapprocher_cod_ab.py`, puis copier `communes_cod_ab.geojson`
dans `api/src/main/resources/referentiel/`.
