# Reporting cartographique en cascade — conception

Date : 2026-12-02. Demande d'Oumar (11 h 28) : « des situations par carte » du pays jusqu'à la concession.

## Intention

Voir d'un coup d'œil où en est la cartographie censitaire et descendre par la carte : régions → districts →
communes → pré-ZD → concessions relevées (unités de dénombrement) → fiche d'une concession. Le reporting
actuel (tableaux, compteurs) reste ; la carte devient la porte d'entrée.

## Objectifs / hors champ

- Objectifs : navigation par clic à chaque niveau ; couleur = situation (affectation puis avancement) ;
  détail d'une pré-ZD = tableau de bord + répartition spatiale des concessions ; fiche concession.
- Hors champ : édition des géométries, impression de cartes, saisie terrain (reste dans CSPro).
- Anti-but : dépendre d'Internet. Le serveur de l'INSTAT peut être hors ligne : pas de fond de carte externe obligatoire.

## Ce qui existe

- PostGIS : communes.geom, pre_zd.geom, ilots.geom (importés en GeoJSON). Pas de géométrie régions/districts.
- Indicateurs par commune / pré-ZD / équipe (ServiceReporting), base de breakout CSWeb lue en lecture seule
  (vue agrégée v_avancement_ilot), MBTiles par pré-ZD déposés dans le volume CSWeb.
- UI Next.js sans bibliothèque de carte.

## Les concessions (source : dictionnaire CARTO2027-STRUCT_MEN.dcf, CSPro 8)

Clé : province, région, district (1 chiffre chacun), commune (2), pré-ZD (3), îlot (3), extension (2), ORDRE (4).
Variables utiles : P_00 type d'unité (1 bâtiment, 2 infrastructure hors structure, 3 site sans-abri, 4 point à
supprimer), P_01 n° bâtiment, P_02/P_03 latitude/longitude (13,9), P_05 précision, P_11 type de coordonnée,
Q_01_A forme, Q_01_B étages, Q_02 occupation, Q_07 usage du local, MO_* ménages (MO_07 effectif), A_12 chef,
A_13 agent, A_10 nb bâtiments, A_11 nb ménages, D_01 date début, D_03 date fin. Codes géo « longs » : A_02N,
A_03N, A_04N. Le dictionnaire STRUCT_DICT (bâtis bureau) porte BATIX/BATIY, BNMEN (ménages), BNMLOC (locaux).

Contrat retenu : une vue `v_concessions` dans la base de breakout, à créer côté CSWeb (SQL fourni dans
docs/DEPLOIEMENT.md), colonnes : pre_zd_code, ilot_numero, numero, type (1..4), latitude, longitude, precision_gps,
forme, etages, occupation, usage_local, nb_locaux, nb_menages, nb_personnes, agent_login, chef_login, date_releve,
cle (clé CSPro complète). La plateforme ne lit que cette vue. Quand la base n'est pas branchée, la pré-ZD affiche
« données terrain non branchées » ; en mode démo (APP_DEMO), des points de démonstration sont générés.

## Approches envisagées

1. **Carte interactive MapLibre GL + GeoJSON servis par l'API** (retenue). Choroplèthe par niveau, clic =
   descente, points des concessions, fond raster facultatif ; en pré-ZD, le MBTiles déjà déposé sert de fond
   via l'API (tuiles lues dans le SQLite). Libre, sans serveur cartographique, fonctionne hors ligne.
2. Cartes SVG générées côté serveur par niveau : léger, sans dépendance, mais pas de zoom, pas de fond, pas de
   points cliquables au niveau pré-ZD. Insuffisant pour la fiche concession.
3. Serveur cartographique (GeoServer / QGIS Server) + client : lourd à exploiter, hors pile Nujum.

## Conception retenue

API (clean architecture : domain/application/infrastructure/presentation)
- Migration V4 : regions.geom et districts.geom (MultiPolygon 4326), recalculés par ST_Union des communes à
  chaque import de géométries communes ; table `concessions_demo` absente : les points démo sont calculés en mémoire.
- `GET /api/carte/regions`, `/districts?region=`, `/communes?district=`, `/pre-zd?commune=` → FeatureCollection,
  propriétés : code, nom, niveau, indicateurs (nbPreZd, preZdAffectees, preZdTerminees, ilots, ilotsTermines,
  structures, menages, tauxAvancement, situation) ; filtré par le périmètre du rôle (ServicePerimetre).
- `GET /api/carte/pre-zd/{code}` : tableau de bord (indicateurs, répartition par type / agent / jour, îlots en
  GeoJSON) ; `GET /api/carte/pre-zd/{code}/concessions` : FeatureCollection de points ;
  `GET /api/carte/concessions/{cle}` : fiche ; `GET /api/carte/pre-zd/{code}/tuiles/{z}/{x}/{y}` : tuile du
  MBTiles publié (sqlite-jdbc), 404 sinon.
- Infrastructure : `SourcesReporting.concessions(preZd)` lit `v_concessions` ; `FournisseurConcessions` choisit
  breakout / démo.

UI (Next.js, MapLibre GL, shadcn)
- Page `/carte` : fil d'Ariane Pays › Région › District › Commune › Pré-ZD ; carte à gauche, à droite la liste
  des unités du niveau (triée par avancement) avec les mêmes couleurs ; clic carte ou liste = descente.
- Couleurs : non affectée (gris), affectée sans données (bleu), en cours (ambre), terminée / validée (vert) ;
  légende fixe. Niveau pré-ZD : îlots + points colorés par type ; « Détails » ouvre le tableau de bord de la
  pré-ZD ; clic sur un point = fiche dans le panneau.
- Fond de carte : aucun par défaut (contours seuls) ; `NEXT_PUBLIC_FOND_CARTE` (URL de tuiles raster) facultatif ;
  en pré-ZD, le MBTiles de la pré-ZD.
- Entrée dans la barre latérale « Carte » (profils web) ; le tableau de bord pointe vers la carte.

Laissé au constructeur : style exact, clustering des points au-delà de 2 000, pagination de la fiche.
