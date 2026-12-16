# Déploiement sur le serveur

Prérequis : un serveur Linux avec Docker Engine 24+ et le plugin `docker compose`, deux noms DNS pointant vers lui
(ex. `affectation.rgph4.instat.mg` et `csweb.rgph4.instat.mg`), ports 80 et 443 ouverts.

## 1. CSWeb Community

Installer CSWeb Community dans son propre dossier, selon sa documentation
(https://bounadrame.github.io/csweb-community/), puis le lancer :

```bash
git clone https://github.com/BOUNADRAME/csweb-community.git
cd csweb-community && cp .env.example .env   # renseigner les mots de passe
docker compose --profile local-postgres up -d
```

Terminer l'assistant d'installation de CSWeb, puis, dans CSWeb :

1. Créer un compte **administrateur** dédié à la plateforme (ex. `plateforme`). Il sert à créer les comptes
   tablette des chefs d'équipe et des agents, et à déposer cartes et manifestes. Son identifiant et son mot de passe
   vont dans `deploy/.env` (`CSWEB_COMPTE_SERVICE`, `CSWEB_MOT_DE_PASSE_SERVICE`). Si l'interface CSWeb n'est pas
   accessible (mot de passe admin perdu), le compte peut être inséré directement dans la table `cspro_users` de la base
   MySQL de CSWeb (rôle `2` = Administrator, mot de passe haché avec `password_hash` de PHP dans le conteneur `csweb-app`).
   Tant que ce compte manque, la plateforme fonctionne mais chaque compte tablette est marqué « À corriger »
   (erreur `401 invalid_grant`) ; une fois le compte créé, le bouton **Recréer dans CSWeb** de la page Comptes pousse
   le compte avec un nouveau code à 4 chiffres.
2. Déposer le dictionnaire de l'application RGPH-4 et configurer le breakout vers PostgreSQL
   (https://bounadrame.github.io/csweb-community/getting-started/first-breakout/).
3. Renseigner `CSWEB_WEBHOOK_JETON` dans `deploy/.env` (valeur de `BREAKOUT_WEBHOOK_TOKEN` du `.env` de CSWeb ;
   `installer-vps.sh` le fait). La plateforme relance alors elle-même le breakout de chaque dictionnaire qu'elle déclare
   (bouton « Dictionnaires CSPro dans CSWeb » ou déclaration automatique), relit toutes les cinq minutes son état par
   `breakout-status-webhook.php`, le relance quand des cas attendent, et alerte (bandeau, alertes sortantes) si les webhooks
   ne répondent pas, si UD_DICT ou LOC_DICT n'ont pas de base cible (Data Settings), si un passage échoue ou si des cas
   attendent plus de 30 minutes (`APP_BREAKOUT_RETARD_MAX_MIN`). Tableau par dictionnaire sur la page Paquets de cartes.

Vérifier les noms Docker du réseau et du volume de fichiers :

```bash
docker network ls | grep csweb      # ex. csweb-community_csweb-network
docker volume ls  | grep csweb      # ex. csweb-community_csweb_files
```

En mode `volume` (par défaut), l'API écrit les cartes et limites dans `map/` et `lim/` à la racine du volume CSWeb ;
le point d'entrée du conteneur crée ces dossiers au démarrage (propriétaire `www-data`, groupe `spring`, droits `2775`),
car la racine du volume appartient à Apache. Sur un serveur où la plateforme n'a pas accès au volume, passer
`CSWEB_MODE_FICHIERS=api` : les dépôts transitent alors par l'API CSWeb avec le compte de service.

Ne pas publier les ports 80/443 de CSWeb : c'est le Nginx de la plateforme qui le publie en HTTPS sur `CSWEB_DOMAINE`.

## 2. Plateforme

```bash
git clone https://github.com/copernix2/rgph4-plateforme-affectation.git
cd rgph4-plateforme-affectation/deploy
cp .env.example .env     # remplacer chaque valeur « a-remplacer »
openssl rand -base64 48  # pour JWT_SECRET
```

Certificat : déposer `fullchain.pem` et `privkey.pem` dans `deploy/nginx/certs/` (certificat INSTAT ou Let's Encrypt,
couvrant les deux noms). Sans certificat, un certificat auto-signé est généré (tests uniquement).

Lancement :

```bash
# seule (tests, formation)
docker compose up -d --build
# branchée sur CSWeb Community
docker compose -f docker-compose.yml -f docker-compose.csweb.yml up -d --build
```

> Toute relance ultérieure d'un conteneur (`up -d --build api ui`, `up -d api`) doit reprendre **les deux fichiers** `-f` : sans
> `docker-compose.csweb.yml`, l'API tourne avec `CSWEB_ACTIF=false` : les fichiers publiés restent **en attente de dépôt**
> (état `depotCsweb = EN_ATTENTE`, visible dans l'historique d'une pré-ZD et dans le bandeau « CSWeb non branché : n fichier(s)
> en attente », `GET /api/systeme/etat`). Dès que l'API est relancée avec CSWeb, la file d'attente est rejouée toute seule
> (toutes les minutes), ou tout de suite avec le bouton « Relancer » du bandeau (`POST /api/systeme/depots/relancer`).
> Un dépôt en échec (volume CSWeb absent, droits) passe en `ECHEC` avec son message et est retenté de la même façon.

Au premier démarrage, le compte `APP_ADMIN_LOGIN` est créé avec `APP_ADMIN_MOT_DE_PASSE` (12 caractères minimum).
Changer ce mot de passe à la première connexion, puis retirer `APP_ADMIN_MOT_DE_PASSE` du `.env`.

Réglages de sécurité du `.env` : `JWT_SECRET` (32 caractères au moins, sinon l'API ne démarre pas) ; `APP_DEMO_MOT_DE_PASSE`
obligatoire dès que `APP_DEMO=true` (plus de valeur par défaut) ; `SWAGGER_ACTIF=false` en production ; `LIMITE_AUTH` et
`LIMITE_AUTH_RAFALE` (connexions par adresse, 20 par minute et rafale de 40 par défaut ; à relever pour des tests automatisés).
Après 10 échecs de connexion sur un login (50 depuis une même adresse), l'API répond 429 pendant 15 minutes ; le compte apparaît
« Verrouillé » dans le menu Comptes, où un superviseur peut le **débloquer** sans attendre (le login et les adresses qui ont
échoué sur ce login sont libérés ; journal `COMPTE_DEVERROUILLE`).

Mots de passe des comptes web (sprint G17) : un mot de passe fixé par l'administrateur ou un superviseur (création,
réinitialisation) est **à changer** par l'intéressé à sa première connexion (l'interface l'y envoie, badge « Mot de passe
initial » dans le menu Comptes) ; passé `APP_SECURITE_MDP_INITIAL_JOURS` (14 par défaut, 0 = jamais), la connexion est refusée
jusqu'à une nouvelle réinitialisation. « Mot de passe oublié » sur la page de connexion envoie un lien à usage unique, valable
`APP_SECURITE_REINITIALISATION_MINUTES` (60), à l'adresse du compte, si `SMTP_HOTE` est renseigné ; le lien pointe sur
`APP_URL` (par défaut `https://$DOMAINE`). Sans SMTP, la page renvoie vers le superviseur. Les comptes de tablette (contrôleur,
chef, agent) ne sont pas concernés : leur code à 4 chiffres est remis par le superviseur.

### Envoi de courriels avec Brevo (offre gratuite)

Les alertes de surveillance (API, CSWeb, breakout, sauvegarde, réplication), les alertes métier (retards par district, résumé
quotidien) et les liens « mot de passe oublié » partent par un relais SMTP. Brevo offre environ 300 courriels par jour sans frais,
ce qui suffit largement (quelques dizaines par jour au plus pendant le test et la cartographie complète).

1. Créer un compte sur brevo.com avec une **adresse dédiée au projet** (pas une adresse personnelle), tant qu'un domaine de
   l'INSTAT n'est pas disponible.
2. **Expéditeurs, domaines et IP dédiées → Expéditeurs → Ajouter un expéditeur** : nom « RGPH-4 Plateforme », adresse dédiée ;
   valider le lien reçu dans cette boîte. Plus tard, avec un domaine INSTAT, l'authentifier (DKIM, DMARC) dans l'onglet Domaines
   et prendre une adresse de ce domaine.
3. **Paramètres SMTP et API → onglet SMTP → Générer une nouvelle clé SMTP** (pas une clé API). Noter l'identifiant affiché
   (de la forme `xxxxxxx@smtp-brevo.com`) et la clé, qui ne s'affiche qu'une fois.
4. Sur le serveur, dans `deploy/.env` de la plateforme (VPS de test : `/opt/rgph4/plateforme/deploy/.env`, `chmod 600`) :

   ```
   SMTP_HOTE=smtp-relay.brevo.com
   SMTP_PORT=587
   SMTP_UTILISATEUR=xxxxxxx@smtp-brevo.com
   SMTP_MOT_DE_PASSE=<clé SMTP>
   APP_ALERTES_EXPEDITEUR=<adresse validée à l'étape 2>
   APP_ALERTES_EXPEDITEUR_NOM=RGPH-4 Plateforme
   APP_ALERTES_DESTINATAIRES=<adresses de l'équipe informatique et cartographie, séparées par des virgules>
   ```

   puis `docker compose -f docker-compose.yml -f docker-compose.csweb.yml up -d api` (l'API relit le fichier au démarrage).
   `installer-vps.sh` ne touche pas à ces lignes.
5. Contrôle : menu **Alertes envoyées → Envoyer un test** (ADMIN). Le statut « Envoyée » confirme le branchement ; un « Échec »
   donne la raison (clé refusée, expéditeur non validé, port bloqué). Si l'hébergeur bloque le port 587, mettre `SMTP_PORT=2525`.

`APP_ALERTES_EXPEDITEUR` est obligatoire avec Brevo : l'identifiant SMTP n'est pas une adresse d'expédition, et un envoi sans
expéditeur valable est refusé par la plateforme avec cette consigne. Les envois à plusieurs destinataires partent en copie cachée.
Les comptes web sans courriel (menu Comptes et profils) ne reçoivent ni alerte ni lien.

Vérification : `docker compose ps` (tous `healthy`/`running`), puis `https://DOMAINE` dans un navigateur.

## 3. Chargement du référentiel

La liste nationale des communes (INSTAT : 23 régions, 115 districts, 1 727 communes avec leur point, nb de fokontany et de ZD)
et les contours des communes (limites COD-AB de Madagascar, HDX/OCHA–BNGRC, rapprochées des codes INSTAT : 1 633 communes sur
1 727, voir `docs/donnees/cod_ab/README.md`) sont **embarqués dans l'API et chargés au premier démarrage** quand la base n'a pas
encore de commune (`APP_REFERENTIEL_CHARGER=true` par défaut). Les contours des districts et des régions en sont déduits. Les
imports ci-dessous servent à mettre la liste à jour ou à compléter les contours manquants.

Menu **Référentiel** (ADMIN ou GEOMATICIEN), dans cet ordre :

| Fichier | Colonnes (CSV, séparateur `;` ou `,`, en-tête obligatoire) |
|---|---|
| Communes | `region_code;region_nom;district_code;district_nom;commune_code;commune_nom[;milieu;longitude;latitude;nb_fokontany;nb_zd;population_projetee]` — la liste nationale du labo (`CODE_COMMUNE_AVEC_MILIEU`) convertie en CSV ; les coordonnées placent chaque commune sur la carte de situation avant l'arrivée de son contour, `nb_zd` donne les ZD prévues, `population_projetee` (projection INSTAT, demande d'Oumar du 06/12) est affichée au contrôle et portée dans le cahier commune de la tablette |
| Pré-ZD | `code` au format `COMMUNE_PPP` (ex. `0101_001`)`[;population_estimee;menages_estimes]` |
| Îlots | `pre_zd_code;numero[;structures_attendues]` |
| Géométries | GeoJSON (propriété `code`), communes puis pré-ZD |

Chaque import a un bouton **Télécharger le modèle** (en-tête + ligne d'exemple).

Puis importer les agents dans le vivier (page **Équipes** → **Importer des agents**, CSV `nom;prenom;telephone;email;zone;equipe;fonction;matricule`,
zone = code de région ou de district) et créer chaque équipe (**Créer une équipe** : phase, chef, agents) : le code
(001…N), le nom (celui du chef), les logins `ZXXXYY` et les mots de passe de tablette à 4 chiffres sont générés,
créés dans CSWeb ; les codes restent lisibles par l'admin et les superviseurs dans le détail de l'équipe (export CSV). La page **Comptes et profils** reste
réservée aux profils web et aux contrôleurs.

Enfin, menu **Paquets de cartes** : pour chaque pré-ZD, déposer la carte (`.mbtiles`), la limite (`lim_*.geojson`)
et les limites d'îlots (`ilot_*_zzzz.geojson`) ; ils sont publiés aussitôt dans CSWeb sous `files/map/map_xxxxxxx.mbtiles`,
`files/lim/lim_xxxxxxx.geojson` et `files/lim/ilot_xxxxxxx_zzzz.geojson` (`xxxxxxx` = code de la pré-ZD sans tiret bas) ; la plateforme
génère en plus `files/lim/ilots_xxxxxxx.geojson`, tous les îlots de la pré-ZD en un seul fichier (un téléchargement sur la tablette).

### Dossier SIG d'une commune (recommandé)

Le labo cartographique livre, par commune, un dossier de shapefiles WGS84 : `lim_com_*` (commune), `lim_fkt_*` (fokontany),
`lim_pzd_*` ou `lim_zdp_*` (pré-ZD), `lim_ilot_*` (îlots) et `bati_com_*` (bâtis numérisés), plus une carte `map_<commune><ppp>.mbtiles` par
pré-ZD. Menu **Référentiel → Dossier SIG d'une commune** : déposer le zip du dossier (le modèle téléchargeable décrit les
attributs attendus). L'import crée ou met à jour la région, le district, la commune, les fokontany, les pré-ZD (population et
ménages estimés) et les îlots (bâtis attendus) avec leurs contours, charge les bâtis comme **données test des concessions** de la
carte de situation, puis publie dans CSWeb `lim_<code>.geojson`, `ilot_<code>_<ilot>.geojson` et `ilots_<code>.geojson` (îlots réunis). Il est rejouable.

Les MBTiles se déposent ensuite pré-ZD par pré-ZD (menu Paquets de cartes), ou d'un coup avec le script :

```powershell
# Windows (PowerShell) — mot de passe demandé, ou dans RGPH4_MDP
.\deploy\scripts\charger-commune.ps1 -Communes D:\madagascar\communes_madagascar.csv -Zip D:\madagascar\SHP_COM_MASINDRAY.zip -Mbtiles D:\madagascar\mbtiles -Url https://localhost:8443 -Login national.demo
```
```bash
# Linux
RGPH4_MDP=... deploy/scripts/charger-commune.sh SHP_COM_MASINDRAY.zip ./mbtiles https://serveur national.demo
```

Correspondance des codes : commune `C_COM_N` (5 chiffres : province, région, district, commune), pré-ZD `C_ZDR` = commune + 3
chiffres (`11614002` → `11614_002`, fichier CSWeb `map_11614002.mbtiles`), îlot `LILOT` (3 chiffres) + extension `EXT` si elle
n'est pas `00`, bâtiment `CODEBATI` (16 chiffres).

## 4. Reporting à partir des données collectées (facultatif)

La plateforme lit deux sources en **lecture seule** ; laisser les variables vides pour les désactiver.

**Base de breakout (PostgreSQL)** : créer un utilisateur en lecture et une vue `v_avancement_ilot`. Les noms de
tables et de colonnes dépendent du dictionnaire ; exemple pour un dictionnaire de listing :

```sql
CREATE USER lecture_rgph4 WITH PASSWORD '...';
CREATE OR REPLACE VIEW v_avancement_ilot AS
SELECT l.pre_zd                        AS pre_zd_code,
       l.ilot                          AS ilot_numero,
       LOWER(l.agent)                  AS agent_login,
       COUNT(DISTINCT l.num_structure) AS structures,
       COUNT(*) FILTER (WHERE l.menage_present = 1) AS menages,
       MAX(l.date_fin)                 AS derniere_maj
FROM rgph4_listing.level_1 l
GROUP BY 1, 2, 3;
GRANT USAGE ON SCHEMA public TO lecture_rgph4;
GRANT SELECT ON v_avancement_ilot TO lecture_rgph4;
```

Colonnes facultatives de `v_avancement_ilot`, lues si elles existent, pour les contrôles de qualité (menu **Contrôles**) :
`structures_sans_gps` (structures sans coordonnées), `structures_hors_pre_zd` (coordonnées hors du polygone de la pré-ZD,
par exemple `COUNT(*) FILTER (WHERE NOT ST_Within(l.geom, z.geom))` avec les géométries importées), `doublons`
(structures en double).

Vue facultative `v_avancement_jour(pre_zd_code, jour, structures, menages)`, une ligne par pré-ZD et par jour de
collecte : elle alimente le rythme (ménages par jour sur les trois derniers jours) et la date de fin projetée.

```sql
CREATE OR REPLACE VIEW v_avancement_jour AS
SELECT l.pre_zd AS pre_zd_code, l.date_fin::date AS jour,
       COUNT(DISTINCT l.num_structure) AS structures, COUNT(*) FILTER (WHERE l.menage_present = 1) AS menages
FROM rgph4_listing.level_1 l GROUP BY 1, 2;
GRANT SELECT ON v_avancement_jour TO lecture_rgph4;
```

Dans `.env` : `APP_TEST_DEBUT` (date de début du test, pour le jour N du tableau de bord), `APP_TEST_DUREE_JOURS`,
et les seuils des contrôles `APP_ZD_MENAGES_MIN` / `APP_ZD_MENAGES_MAX` (taille d'une ZD) et `APP_JOURS_SANS_DONNEES`.

**Métadonnées CSWeb (MySQL)** : `GRANT SELECT ON csweb.cspro_sync_history TO 'lecture_rgph4'@'%';`
donne la dernière synchronisation de chaque tablette.

**Carte de situation (menu Carte de situation)** : la cascade régions → districts → communes → pré-ZD n'a besoin que
des géométries importées (menu Référentiel). Le tableau de bord d'une pré-ZD (répartition spatiale des concessions,
fiche d'une concession) lit une vue `v_concessions` dans la base de breakout, une ligne par unité relevée par les
agents (dictionnaire CARTO2027 STRUCT_MEN : P_00 type, P_02/P_03 coordonnées, Q_* bâtiment, MO_* ménages) :

```sql
CREATE OR REPLACE VIEW v_concessions AS
SELECT s.cle                                  AS cle,            -- clé CSPro complète (texte, unique)
       s.a_02 || s.a_03 || s.a_04 || '_' || s.a_06 AS pre_zd_code, -- code pré-ZD de la plateforme (ex. 9901_001)
       s.a_09                                 AS ilot_numero,    -- numéro d'îlot (ex. 001)
       s.p_01                                 AS numero,         -- n° de l'unité dans l'îlot
       s.p_00                                 AS type,           -- 1 bâtiment, 2 infrastructure, 3 site sans-abri, 4 à supprimer
       s.p_02                                 AS latitude,
       s.p_03                                 AS longitude,
       s.p_05                                 AS precision_gps,  -- mètres
       s.q_01_a AS forme, s.q_01_b AS etages, s.q_02 AS occupation, s.q_07::text AS usage_local,
       s.nb_locaux, s.nb_menages, s.nb_personnes,                -- agrégats des enregistrements MO
       LOWER(s.a_13)                          AS agent_login,
       LOWER(s.a_12)                          AS chef_login,
       s.d_03                                 AS date_releve     -- timestamp
FROM rgph4_carto.struct_men s;
GRANT SELECT ON v_concessions TO lecture_rgph4;
```

**CARTO2027 refondue : plus aucune vue à poser.** Depuis le 10/12/2026 la plateforme interroge directement les tables du
breakout CSWeb Community des dictionnaires UD (`ud_level-1`, `ud_cases`, `ud_ud_p`, `ud_ud_q`, `ud_ud_meta`, `ud_ud_id`) et LOC
(`loc_level-1`, `loc_cases`, `loc_loc_rec`, `loc_loc_meta`), toutes dans `public` (requêtes dans
`infrastructure/reporting/RequetesBreakoutCarto2027`). Les vues `v_*` ci-dessus restent le contrat pour un autre dictionnaire ;
pour CARTO2027 elles sont facultatives (`deploy/sql/vues_breakout_carto2027.sql`, même logique, pratique pour une analyse à la main).
La redéclaration d'un dictionnaire dans CSWeb régénère ses tables : `lecture_rgph4` doit avoir `ALTER DEFAULT PRIVILEGES IN SCHEMA
public GRANT SELECT ON TABLES` (posé par `installer-vps.sh`). Le breakout se déclare dans CSWeb (Data Settings, ou table
`cspro_dictionaries_schema`) puis se lance avec `php bin/console csweb:process-cases-by-dict UD_DICT` (puis `LOC_DICT`, `MEN_DICT`)
dans le conteneur CSWeb, et à nouveau après chaque redéclaration du dictionnaire (tant qu'il n'a pas tourné, les tables sont
vides et la plateforme signale « breakout indisponible »).

Les noms de tables dépendent du breakout généré par CSWeb pour le dictionnaire ; seules les colonnes de la vue
comptent. Avec CARTO2027 refondue (04/12/2026), la clé de chaque cas commence par l'univers de synchronisation
`ZXXX` (phase + numéro d'équipe, un seul item `*_EQUIPE` sur 4 positions depuis le 06/12/2026, plus d'item `*_PHASE`) :
`REF_PREZD` = ZXXX + pré-ZD (8), `BATI` = ZXXX + pré-ZD + îlot (5) + n° (3), `UD` = ZXXX + pré-ZD + îlot + agent (6) + n° (4).
L'item `*_EQUIPE` est donc disponible dans les tables du breakout : exposer `s.ud_equipe AS equipe` dans les vues (colonne
facultative, son premier chiffre distingue la formation du terrain ; utile pour purger les cas d'une équipe réaffectée), et dériver `pre_zd_code` de l'item
pré-ZD plutôt que des codes géographiques. Sans cette vue, la carte reste disponible et le tableau de bord d'une pré-ZD indique que les données
terrain ne sont pas branchées (en démonstration, `APP_DEMO=true`, des points de démonstration sont générés dans
les contours des pré-ZD affectées).

Le fond de la carte de situation est, par défaut, vide (plateforme hors ligne) ; en pré-ZD, le MBTiles déposé dans
le paquet de cartes sert de fond. Pour un fond en ligne (OpenStreetMap, serveur de tuiles interne), définir
`FOND_CARTE_URL` dans `.env` (pris en compte au **build** de l'image `ui`), par exemple
`https://tile.openstreetmap.org/{z}/{x}/{y}.png`.

Adapter `REPORTING_*_URL` dans `.env` (hôtes Docker du réseau CSWeb : `postgres`, `mysql`).

## 5. Côté application CSPro

**Univers de synchronisation (règle du 04/12/2026).** Tout ce qui part vers une tablette est rangé sous la clé `ZXXX` =
phase + numéro d'équipe (ex. `1001`), préfixe commun des logins `ZXXXYY` de l'équipe. Côté CSPro, cette clé est l'univers
de `syncdata` pour **tous** les dictionnaires (jamais une liste de pré-ZD) ; côté plateforme, c'est le dossier de l'équipe
dans CSWeb. Les cartes (`map/`, `lim/`) sont téléchargées à part avec `syncfile`, d'après le manifeste.

Chaque équipe a un manifeste `RGPH4/equipes/<ZXXX>/manifest.json` dans CSWeb, republié à chaque affectation
ou publication de carte :

```json
{ "format": 1, "univers": "1001", "phase": 1, "equipe": "001", "genere_le": "2026-12-01T10:00:00Z",
  "chef": "chef.0101", "agents": [ { "login": "agent.0101a", "nom": "..." } ],
  "communes": [ { "code": "0101", "nom": "...",
                  "vecteur": { "fichier": "0101_v01_vect.mbtiles", "version": 1, "taille": 123456, "md5": "...",
                               "chemin": "RGPH4/cartes/0101/0101_v01_vect.mbtiles" } } ],
  "pre_zd": [ { "code": "0101_001", "commune": "0101", "statut": "EN_COURS",
                "raster": { "fichier": "map_0101001.mbtiles", "version": 2, "taille": 98765, "md5": "...",
                            "chemin": "map/map_0101001.mbtiles" },
                "limite": { "fichier": "lim_0101001.geojson", "version": 1, "taille": 2345, "md5": "...",
                            "chemin": "lim/lim_0101001.geojson" },
                "zds": [ { "numero": "1", "limite": { "fichier": "zd_0101001_1.geojson", "version": 1, "taille": 2345, "md5": "...",
                                                      "chemin": "lim/zd_0101001_1.geojson" } } ],
                "localites": [ { "nom": "Ambohimanga", "type": "VILLAGE", "menages_estimes": 120, "longitude": 47.52, "latitude": -18.9 } ],
                "ilots": [ { "numero": "001", "agent": "100101", "statut": "A_FAIRE",
                             "limite": { "fichier": "ilot_0101001_001.geojson", "version": 1, "taille": 1234, "md5": "...",
                                         "chemin": "lim/ilot_0101001_001.geojson" } } ] } ] }
```

L'application télécharge le manifeste (`syncfile(GET, ...)`), compare les md5 avec les fichiers présents sur la
tablette et ne télécharge que les cartes nouvelles ou modifiées. Un agent ne voit que les îlots qui lui sont confiés.

**Cas CSPro écrits par la plateforme (05/12/2026).** Depuis cette date le mobile n'a plus besoin du manifeste : la plateforme
écrit directement dans CSWeb, à chaque affectation, les cas des dictionnaires que la tablette reçoit par `syncdata` avec son
univers `ZXXX` : `REF_PREZD_DICT` (une pré-ZD affectée ; `RP_STATUT` 9 quand elle est retirée), `BATI_DICT` (bâtis du labo),
`AFFECT_DICT` (lots d'îlots confiés depuis le bureau) et `EQUIPE_TERRAIN_DICT` (chefs et agents). Quand CSWeb ne connaît pas
un de ces dictionnaires, la plateforme le **déclare elle-même** (`POST /api/dictionaries/`, à partir de sa copie embarquée) puis
renvoie les cas ; le compte de service doit donc être administrateur CSWeb. Si CSWeb refuse quand même, les cas restent « à envoyer »
et l'erreur apparaît dans le bandeau et dans `GET /api/equipes/{id}/cas-csweb`. Les `.dcf` embarqués dans l'API
(`api/src/main/resources/cspro/`) doivent rester identiques à ceux de l'application mobile : un changement de dictionnaire se
reporte dans ces copies (positions calculées depuis le `.dcf`) et dans CSWeb. Le manifeste reste publié pendant la transition.
Dans la copie embarquée, `RP_STATUT` (1 numérique) est en fin de `RP_REC` et `CXID`/`CX101` de EQUIPE_TERRAIN font 6 caractères
(login `ZXXXYY`) : à aligner avec les `.dcf` finals de CARTO2027.

### Version de l'application (sprint G7)

CSWeb garde, pour chaque synchronisation, le login et l'identifiant de l'appareil (table `cspro_sync_history`, colonne
`device`), mais pas la version de l'application. Pour que le menu **Appareils** signale les tablettes en retard de mise à
jour, l'application dépose à chaque synchronisation un fichier vide nommé `<login>_<version>.txt` dans `RGPH4/versions/` :

```
// CSPro, après syncconnect : la version est celle de l'application (constante VERSION de l'appli)
syncfile(PUT, "/version_locale.txt", "RGPH4/versions/" + login + "_" + VERSION + ".txt");
```

La version attendue est `APP_VERSION_APPLI` dans `deploy/.env` ; vide, aucun contrôle n'est fait.

### Carte choroplèthe et export PNG (sprint G8)

Dans le menu **Carte de situation**, le sélecteur « Coloration » passe de la situation (catégories) à une choroplèthe :
part des pré-ZD avec données reçues, ou part des îlots terminés, en six classes (0, 1-24, 25-49, 50-74, 75-99, 100 %), sur
les contours COD-AB des régions et districts (migration V4) comme sur les communes et les pré-ZD. « Exporter en PNG »
enregistre l'image de la carte avec son titre et sa légende (rendu du navigateur, aucun appel serveur).

### Rapport de coordination (sprint G9)

Menu **Rapports** (administrateur, superviseur national ou régional) : « Générer le rapport » produit un PDF sur la semaine
écoulée par défaut, ou sur la période choisie (`du`, `au`, jusqu'à un an, pas au-delà d'aujourd'hui),
(situation d'ensemble, points d'attention, avancement par région et district, équipes sans synchronisation depuis 48 h,
anomalies des contrôles, signalements, rythme de listing et date de fin projetée) sur le périmètre du profil, l'archive dans
le stockage (`rapports/rapport_hebdo_<national|région>_<horodatage>.pdf`, volume `paquets`) et le journalise
(`RAPPORT_GENERE`). Les rapports archivés restent téléchargeables ; un régional ne voit que les siens et les nationaux.

## 6. Exploitation

### Déploiement automatique sur le serveur de test (action GitHub, même montage que Nujum)

`.github/workflows/deploy-vps.yml` : quand la CI est verte sur `feat/plateforme-v1` (ou `main`), GitHub pousse le commit vers
le dépôt miroir du VPS (`/opt/rgph4/depot.git`, branche `deploiement`), tire dans `/opt/rgph4/plateforme`, reconstruit
`api ui nginx` et attend la sonde. Déclenchement manuel possible (onglet Actions → « Déploiement VPS » → Run workflow, avec
la liste des services). Mêmes étapes que `deploy/scripts/deployer-vps.ps1`, qui reste utilisable depuis un PC.

À poser une fois :

1. Sur le VPS (en root), une clé dédiée au déploiement, sans phrase de passe :
   ```bash
   ssh-keygen -t ed25519 -N "" -C "github-deploiement" -f /root/.ssh/github_deploiement
   cat /root/.ssh/github_deploiement.pub >> /root/.ssh/authorized_keys
   cat /root/.ssh/github_deploiement      # clé privée à copier dans GitHub, puis à supprimer du serveur : rm /root/.ssh/github_deploiement
   ```
2. Dans le dépôt GitHub, Settings → Secrets and variables → Actions → New repository secret : nom `VPS_SSH_KEY`, valeur = le contenu
   complet de la clé privée (de `-----BEGIN` à `-----END`). Variables facultatives : `VPS_HOST`, `VPS_SONDE`.

Limite GitHub : le déclenchement automatique (`workflow_run`) et l'onglet Actions ne voient que les workflows présents sur la
branche par défaut (`main`). Tant que `feat/plateforme-v1` n'est pas fusionnée, le déploiement se lance à la main par l'API :
`gh api -X POST repos/copernix2/rgph4-plateforme-affectation/actions/workflows/deploy-vps.yml/dispatches -f ref=feat/plateforme-v1`.

Pour révoquer : retirer la ligne `github-deploiement` de `/root/.ssh/authorized_keys` et supprimer le secret.

Après un `docker compose up -d --build api ui`, Nginx suit automatiquement la nouvelle adresse des conteneurs
(résolveur Docker `127.0.0.11` et amonts en variables dans `deploy/nginx/*.conf.template`) ; aucun rechargement
n'est nécessaire. Si une version antérieure de l'image Nginx est encore en service, la reconstruire une fois :
`docker compose up -d --build nginx`.

- Alertes métier (sprint G6) : toutes les heures, les districts qui portent des anomalies des types `APP_ALERTES_METIER_TYPES`
  (tablette sans synchro depuis 48 h, pré-ZD sans donnée, carte absente…) reçoivent un message aux superviseurs du district et
  de la région (courriel du compte, menu Comptes et profils) et sur le webhook, au plus une fois par `APP_ALERTES_METIER_RAPPEL_HEURES` ;
  un résumé quotidien part au national à `APP_ALERTES_METIER_RESUME_HEURE` (fuseau `APP_ALERTES_METIER_FUSEAU`) vers
  `APP_ALERTES_DESTINATAIRES` et les comptes nationaux. Canaux : SMTP (`SMTP_*`) et webhook (`APP_ALERTES_WEBHOOK`, qui peut
  pointer vers une passerelle WhatsApp ou n8n). Sans canal, les alertes sont seulement consignées ; le menu **Alertes envoyées**
  montre l'historique, les règles, et permet « Vérifier maintenant » et « Envoyer un test » (admin).
- Sauvegarde (sprint G14) : `bash deploy/scripts/sauvegarder.sh`, posé en cron quotidien (02 h 30) par `installer-vps.sh`.
  Archive la base de la plateforme (`pg_dump --clean`), les fichiers reçus (volume `paquets`), les bases CSWeb (MySQL,
  breakout PostgreSQL) et les fichiers CSWeb ; chiffre avec `SAUVEGARDE_CLE` (openssl AES-256) et copie hors site vers
  `SAUVEGARDE_DESTINATION` (`user@hote:/chemin` par SSH, ou `rclone:remote:chemin`) ; garde 14 jours. Réglages dans
  `deploy/sauvegarde.env` (modèle `sauvegarde.env.example`). **La clé doit être conservée hors du serveur** : sans elle,
  les archives sont illisibles. L'état de la dernière sauvegarde (`/app/paquets/.sauvegarde.json`) est repris par
  `/api/systeme/etat`, par la sonde et par le bandeau de l'interface (absente, en retard de plus de 26 h, en échec, sur
  place seulement).
- Réplication et bascule (sprint G15, recommandation BCR) : un second serveur garde une copie à jour de la base.
  - **Principal** : `.env` avec `REPLICATION_PASSWORD`, `REPLICATION_SECONDAIRE` (adresse CIDR du secondaire) et
    `REPLICATION_FICHIERS_DESTINATION` ; relancer avec `-f docker-compose.primaire.yml` (rôle `replicateur`, `wal_level=replica`,
    port 5432 publié : **l'ouvrir seulement vers le secondaire**, pare-feu ou tunnel WireGuard). Sur une base déjà créée,
    exécuter une fois `docker compose … exec postgis rgph4-replication-init`. Cron : `replication.sh fichiers` (rsync du volume
    des paquets et des fichiers CSWeb, par exemple toutes les 15 minutes).
  - **Secondaire** : même dépôt, `.env` avec `PRIMAIRE_HOTE`, `PRIMAIRE_PORT`, le même `REPLICATION_PASSWORD` et les
    secrets de la plateforme ; `docker compose -f docker-compose.yml -f docker-compose.secondaire.yml up -d postgis` copie la base
    (`pg_basebackup`) puis la suit en flux (secours chaud, lecture seule). Rien d'autre ne tourne tant qu'il n'y a pas de bascule.
  - **Suivi** : `bash deploy/scripts/replication.sh etat` sur l'un ou l'autre ; avec `APP_SURVEILLANCE_REPLICATION_ATTENDUE=true`
    (posé par `docker-compose.primaire.yml`), la surveillance signale `REPLICATION_ABSENTE` (aucun secondaire) et
    `REPLICATION_EN_RETARD` (plus de `APP_SURVEILLANCE_REPLICATION_RETARD_MAX_MO`, 64 Mo) ; `/api/systeme/etat.replication`.
  - **Bascule** (principal perdu) : sur le secondaire, `bash deploy/scripts/replication.sh basculer` : promotion de la base
    (`pg_promote`), restauration des fichiers rsyncés dans le volume, démarrage d'`api`, `ui`, `nginx` ; puis pointer le DNS
    (`DOMAINE`, `CSWEB_DOMAINE`) vers le secondaire (TTL court, 300 s, conseillé) et renouveler le certificat. CSWeb suit la
    même logique avec sa propre base (MySQL) : sauvegarde `sauvegarder.sh` restaurée sur le second site, ou réplication MySQL.
  - **Retour** : l'ancien principal, réparé, devient secondaire du nouveau : `PRIMAIRE_HOTE` dans son `.env`, puis
    `replication.sh retour` (sa base locale est réinitialisée par copie). La procédure a été répétée sur deux conteneurs
    PostGIS le 04/12/2026 (copie initiale, écriture répliquée, promotion, écriture sur le promu).
- Restauration : `bash deploy/scripts/restaurer.sh /opt/rgph4/sauvegardes/<horodatage> [--csweb]` (`SAUVEGARDE_CLE`
  posée). **Test de restauration conseillé chaque mois** sur la machine de secours : installer la plateforme avec
  `installer-vps.sh`, copier un dossier de sauvegarde, lancer `restaurer.sh`, se connecter et ouvrir la page Paquets.
- Surveillance (sprint G16) : l'API vérifie toutes les cinq minutes les sources CSWeb, les dépôts en échec, l'espace
  disque du stockage (`APP_SURVEILLANCE_DISQUE_MIN_MO`, 2 Go), le certificat TLS (`nginx/certs/fullchain.pem`, alerte à
  moins de 14 jours) et la sauvegarde. Chaque apparition ou disparition d'un problème est journalisée et envoyée par
  webhook (`APP_ALERTES_WEBHOOK`) et par courriel (`SMTP_*`, `APP_ALERTES_DESTINATAIRES`). Sonde publique pour un
  service d'uptime : `GET /api/systeme/sonde` répond 200 `{"etat":"OK"}` ou 503 `{"etat":"DEGRADE","problemes":[codes]}`.
- Mise à jour : `git pull && docker compose ... up -d --build` (les migrations Flyway s'appliquent au démarrage).
- Journal : menu **Journal** ; il est en ajout seul (aucune modification possible, y compris en base).
- Journaux techniques : `docker compose logs -f api`.
