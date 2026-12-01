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
   tablette des chefs d'équipe et des agents, et à déposer cartes et manifestes.
2. Déposer le dictionnaire de l'application RGPH-4 et configurer le breakout vers PostgreSQL
   (https://bounadrame.github.io/csweb-community/getting-started/first-breakout/).

Vérifier les noms Docker du réseau et du volume de fichiers :

```bash
docker network ls | grep csweb      # ex. csweb-community_csweb-network
docker volume ls  | grep csweb      # ex. csweb-community_csweb_files
```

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

Au premier démarrage, le compte `APP_ADMIN_LOGIN` est créé avec `APP_ADMIN_MOT_DE_PASSE` (12 caractères minimum).
Changer ce mot de passe à la première connexion, puis retirer `APP_ADMIN_MOT_DE_PASSE` du `.env`.

Vérification : `docker compose ps` (tous `healthy`/`running`), puis `https://DOMAINE` dans un navigateur.

## 3. Chargement du référentiel

Menu **Référentiel** (ADMIN ou SUPERVISEUR_NATIONAL), dans cet ordre :

| Fichier | Colonnes (CSV, séparateur `;` ou `,`, en-tête obligatoire) |
|---|---|
| Communes | `region_code;region_nom;district_code;district_nom;commune_code;commune_nom[;milieu]` |
| Pré-ZD | `code` au format `COMMUNE_PPP` (ex. `0101_001`)`[;population_estimee;menages_estimes]` |
| Îlots | `pre_zd_code;numero[;structures_attendues]` |
| Géométries | GeoJSON (propriété `code`), communes puis pré-ZD |

Chaque import a un bouton **Télécharger le modèle** (en-tête + ligne d'exemple).

Puis importer les équipes, chefs et agents (menu **Import équipes et agents**, CSV
`equipe_code;equipe_nom;district_code;role;numero;nom;prenom;telephone;email`, role = CHEF ou AGENT) : les équipes
manquantes sont créées, les logins `ZXXXYY` et les mots de passe de tablette sont générés, créés dans CSWeb et rendus
une seule fois dans le compte rendu (à exporter). `APP_TEST_PHASE` fixe le chiffre Z (1 par défaut). Les menus
**Équipes** et **Comptes et profils** restent disponibles pour les créations manuelles.

Enfin, menu **Paquets de cartes** : pour chaque pré-ZD, déposer la carte (`.mbtiles`), la limite (`lim_*.geojson`)
et les limites d'îlots (`ilot_*_zzzz.geojson`) ; ils sont publiés aussitôt dans CSWeb sous `files/map/map_xxxxxxx.mbtiles`,
`files/lim/lim_xxxxxxx.geojson` et `files/lim/ilot_xxxxxxx_zzzz.geojson` (`xxxxxxx` = code de la pré-ZD sans tiret bas).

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

Dans `.env` : `APP_TEST_DEBUT` (date de début du test, pour le jour N du tableau de bord), `APP_TEST_DUREE_JOURS`, `APP_TEST_PHASE` (chiffre Z des logins ZXXXYY),
et les seuils des contrôles `APP_ZD_MENAGES_MIN` / `APP_ZD_MENAGES_MAX` (taille d'une ZD) et `APP_JOURS_SANS_DONNEES`.

**Métadonnées CSWeb (MySQL)** : `GRANT SELECT ON csweb.cspro_sync_history TO 'lecture_rgph4'@'%';`
donne la dernière synchronisation de chaque tablette.

Adapter `REPORTING_*_URL` dans `.env` (hôtes Docker du réseau CSWeb : `postgres`, `mysql`).

## 5. Côté application CSPro

Chaque équipe a un manifeste `RGPH4/equipes/<CODE_EQUIPE>/manifest.json` dans CSWeb, republié à chaque affectation
ou publication de carte :

```json
{ "format": 1, "equipe": "EQ-0101", "genere_le": "2026-12-01T10:00:00Z",
  "chef": "chef.0101", "agents": [ { "login": "agent.0101a", "nom": "..." } ],
  "communes": [ { "code": "0101", "nom": "...",
                  "vecteur": { "fichier": "0101_v01_vect.mbtiles", "version": 1, "taille": 123456, "md5": "...",
                               "chemin": "RGPH4/cartes/0101/0101_v01_vect.mbtiles" } } ],
  "pre_zd": [ { "code": "0101_001", "commune": "0101", "statut": "EN_COURS",
                "raster": { "fichier": "map_0101001_v02.mbtiles", "version": 2, "taille": 98765, "md5": "...",
                            "chemin": "map/map_0101001.mbtiles" },
                "limite": { "fichier": "lim_0101001_v01.geojson", "version": 1, "taille": 2345, "md5": "...",
                            "chemin": "lim/lim_0101001.geojson" },
                "ilots": [ { "numero": "001", "agent": "100101", "statut": "A_FAIRE",
                             "limite": { "fichier": "ilot_0101001_001_v01.geojson", "version": 1, "taille": 1234, "md5": "...",
                                         "chemin": "lim/ilot_0101001_001.geojson" } } ] } ] }
```

L'application télécharge le manifeste (`syncfile(GET, ...)`), compare les md5 avec les fichiers présents sur la
tablette et ne télécharge que les cartes nouvelles ou modifiées. Un agent ne voit que les îlots qui lui sont confiés.

## 6. Exploitation

- Sauvegarde : `docker compose exec postgis pg_dump -U rgph4 rgph4 | gzip > rgph4_$(date +%F).sql.gz` (quotidien,
  copié hors serveur), plus le volume `paquets`.
- Mise à jour : `git pull && docker compose ... up -d --build` (les migrations Flyway s'appliquent au démarrage).
- Journal : menu **Journal** ; il est en ajout seul (aucune modification possible, y compris en base).
- Journaux techniques : `docker compose logs -f api`.
