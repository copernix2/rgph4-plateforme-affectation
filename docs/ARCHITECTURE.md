# RGPH-4 Madagascar – Plateforme d'affectation et de reporting

Cadrage technique de la plateforme web qui pilote la cartographie censitaire numérique du RGPH-4
(test sur 60 équipes, puis déploiement). Elle forme **un seul outil** pour :

1. l'affectation hiérarchique du travail (commune → équipe, pré-ZD → équipe, lot d'îlots → agent) ;
2. la gestion des paquets de cartes versionnés (raster par pré-ZD, mosaïque vectorielle par commune) ;
3. la soumission et la validation du découpage final en ZD ;
4. le reporting par équipe ;
5. la sécurité (HTTPS, comptes nominatifs, rôles, journalisation).

Comptes de tablette : mêmes identifiant et mot de passe dans la plateforme et dans CSWeb (rôle CSWeb transmis en chaîne,
exigence du schéma JSON de CSWeb). Un profil web exige 8 caractères ; un compte de tablette accepte le code à 4 chiffres de la
convention. `POST /api/utilisateurs/{id}/compte-tablette` recrée le compte dans CSWeb avec un nouveau code rendu une seule fois
(compte jamais synchronisé, en erreur ou réactivé).

La plateforme ne remplace pas CSWeb : **CSWeb Community reste le serveur de synchronisation des tablettes**
(données CSPro, fichiers, comptes de l'application). La plateforme s'y branche.

---

## 1. Stack (identique à Nujum)

| Couche | Technologie | Remarque |
|---|---|---|
| API | Java 21, Spring Boot 3.5.7 | Clean Architecture : `domain`, `application`, `infrastructure`, `presentation` |
| Sécurité | Spring Security, JWT (jjwt 0.12) + refresh token | Comptes nominatifs, BCrypt, rôles via `@PreAuthorize` |
| Base | PostgreSQL 16 + PostGIS | Migrations Flyway (`api/src/main/resources/db/migration`) |
| Cache | Redis 7 | Cache Spring (référentiel, reporting) |
| Doc API | springdoc-openapi (Swagger UI) | `/swagger-ui.html` |
| Interface | Next.js 16, React 19, TypeScript, Tailwind 4, shadcn/ui | TanStack Query, axios, zod, react-hook-form |
| Déploiement | Docker Compose + Nginx (TLS) | À côté du compose de CSWeb Community, sur le même réseau Docker |

## 2. Vue d'ensemble

```
                 Navigateur (central, superviseurs, chefs d'équipe)
                                │ HTTPS 443
                       ┌────────▼────────┐
                       │  Nginx (TLS)    │  /        → ui:3000   (Next.js)
                       │                 │  /api/    → api:8080  (Spring Boot)
                       │                 │  /csweb/  → csweb-app:80 (CSWeb Community)
                       └──┬──────┬───────┘
          ┌───────────────┘      └──────────────┐
   ┌──────▼──────┐   ┌──────────┐        ┌──────▼─────────────────────┐
   │ api (Spring)│──▶│ postgis  │        │ CSWeb Community (PHP)      │
   │             │──▶│ redis    │        │  MySQL métadonnées         │
   │             │──── REST /api/token, /api/users ──▶ comptes tablette │
   │             │──── volume csweb_files ou PUT /api/files ──▶ cartes │
   │             │◀─── lecture seule : breakout PostgreSQL, sync history│
   └─────────────┘                        └──────▲─────────────────────┘
                                                 │ synchro CSPro (HTTPS)
                                      Tablettes chefs d'équipe ──Bluetooth──▶ agents
```

## 3. Chaîne d'affectation (règles retenues le 01/12/2026)

| Étape | Qui | Objet | Règle |
|---|---|---|---|
| 1 | Niveau national | Commune → équipe | Toute la commune (toutes les pré-ZD libres) **ou une partie** (un ensemble de pré-ZD choisies). Une commune peut recevoir plusieurs équipes. |
| 2 | Niveau national | Pré-ZD → équipe | Une pré-ZD a **une seule** équipe, qui doit être affectée à la commune de la pré-ZD. Jamais d'affectation directe à un agent. |
| 3 | Chef d'équipe | Lot d'îlots → agent | Uniquement les îlots des pré-ZD de son équipe, et à un agent de son équipe. |
| 4 | Chef d'équipe | Découpage pré-ZD → ZD | En fin de processus. Soumis à la validation. |
| 5 | Superviseur national ou contrôleur | Validation du découpage | Valide (pré-ZD `VALIDEE`) ou rejette avec motif (retour `EN_COURS`). |

Statuts d'une pré-ZD : `A_AFFECTER` → `AFFECTEE` → `EN_COURS` → `DECOUPAGE_SOUMIS` → `VALIDEE`.

## 4. Rôles

| Rôle | Périmètre | Droits principaux |
|---|---|---|
Profils de la **plateforme web** :

| Rôle | Périmètre | Droits principaux |
|---|---|---|
| `ADMIN` | National | Tout, dont comptes et journal |
| `SUPERVISEUR_NATIONAL` | National | Référentiel, équipes, comptes, affectations 1-2, paquets de cartes, validation 5, journal, tableau de bord national |
| `SUPERVISEUR_REGIONAL` | Sa région | Tableau de bord et détail des communes de la région, récupération des données CSWeb |
| `SUPERVISEUR_DEPARTEMENTAL` | Son district | Tableau de bord et détail des communes du district, récupération des données CSWeb |

Profils **mobiles** (comptes tablette créés dans CSWeb, accès web limité) :

| Rôle | Périmètre | Droits principaux |
|---|---|---|
| `CONTROLEUR` | Son district | Validation 5 des découpages des équipes du district |
| `CHEF_EQUIPE` | Son équipe | Affectation 3, soumission 4, lecture de son équipe |
| `AGENT` | Ses îlots | Ses îlots. Pas d'accès web d'administration |

### Permissions et rôles paramétrables (12/12/2026, modèle KATS PRAPS-2)

Depuis le 12/12 les droits ne sont plus figés par rôle dans le code mais portés par un **catalogue de permissions**
(`Permission.java`, 43 codes `domaine.action` groupés par rubrique du menu : `tableau_bord.lire`, `referentiel.importer`,
`equipes.gerer`, `decoupages.decider`, `comptes.gerer`, `droits.gerer`…) et par des **rôles paramétrables** (tables
`roles`, `role_permissions`, `utilisateur_roles`, V28). Chaque route de l'API exige une permission
(`@PreAuthorize("hasAuthority('x.y')")`) et chaque page du menu en dépend (`ui/lib/navigation.ts`). Les permissions de la
session sont relues en base à chaque requête (`ServiceDetailsUtilisateur` → `ServiceDroits.permissionsDe`), donc un
changement de la matrice prend effet immédiatement, sans reconnexion.

- Les 8 rôles existants sont semés comme **rôles système** (`ServiceDroits.semerRolesSysteme`, rejouable) avec exactement
  les droits décidés le 03/12 (tableau ci-dessus) ; ils ne se suppriment pas, mais l'ADMIN peut en modifier les
  permissions depuis la page **Rôles et droits** (`/droits`, `GET /api/droits`, permission `droits.gerer`).
- L'ADMIN peut **créer d'autres rôles** (`POST /api/droits/roles`, code `[A-Z0-9_]`, matrice à cocher) et les supprimer
  s'ils ne sont attribués à aucun compte. Les permissions **sensibles** demandent une confirmation dans la page ; les
  permissions **verrouillées** (`comptes.gerer`, `droits.gerer`) ne peuvent pas être retirées au rôle ADMIN.
- Un compte garde son **profil de base** (`Utilisateur.role`, qui pilote le périmètre région/district, les comptes
  tablette et la logique d'équipe) et peut porter **plusieurs rôles supplémentaires** (`roles` dans `POST/PUT
  /api/utilisateurs/{id}` ; colonne `profil` de l'import sous la forme `SUPERVISEUR_REGIONAL,ROLE_A,ROLE_B`). Ses
  permissions sont l'union de celles de son profil de base et de ses rôles ; `/api/auth/me` les expose.
- Toute modification de rôle ou d'attribution est tracée dans le journal (`objet DROITS` : `ROLE_CREE`, `ROLE_MODIFIE`,
  `ROLE_SUPPRIME`, `ROLES_ATTRIBUES`), affiché en bas de la page Rôles et droits.
- Écart par rapport au 03/12 : la page Comptes et profils s'ouvre à qui porte `comptes.mot_de_passe` (superviseurs
  régional et départemental y voient les comptes de leur périmètre pour réinitialiser un mot de passe ou un code tablette).

### Menu de l'interface (réorganisé le 04/12/2026)

Le plan du menu vit dans `ui/lib/navigation.ts` (données pures, sans React) : la barre latérale l'affiche et le
layout s'en sert comme garde par route (une sous-page hérite des rôles de sa page). Les rubriques suivent le
déroulé du travail ; chaque profil ne voit que les liens qu'il peut ouvrir, et une rubrique vide disparaît.

| Rubrique | Pages |
|---|---|
| Mon travail | Mon équipe (chef), Mes îlots (agent) |
| Vue d'ensemble | Tableau de bord, Carte de situation, Communes |
| Référentiels et cartes | Référentiel (imports), Paquets de cartes |
| Équipes et affectation | Équipes, Communes → équipes, Pré-ZD → équipes |
| Contrôle qualité | Découpages en ZD, Contrôles (anomalies), ZD validées |
| Terrain et logistique | Signalements, Appareils, Matériel |
| Rapports et exports | Rapports, Export des structures |
| Administration | Comptes et profils, Alertes envoyées, Journal |

Au-delà de trois rubriques, elles se replient : Mon travail, Vue d'ensemble et la rubrique de la page ouverte sont
dépliées par défaut, et le choix de l'utilisateur est gardé dans le navigateur. Le test `ui/tests/navigation.test.ts`
fige les droits de chaque page et vérifie que toute page de `app/(app)` est au menu.

La vue **Détail d'une commune** (`/communes/{code}`) montre, pré-ZD par pré-ZD : l'équipe et ses agents,
la carte raster publiée (version), l'arrivée des données dans CSWeb (vue de breakout), la dernière
synchronisation et le retard (> 48 h). Le bouton « Récupérer les données CSWeb » exporte ces données en CSV
pour le labo SIG.

La page **Contrôles** (`/api/reporting/anomalies`, inspirée des rapports du PIGOR de l'ANSD) liste les anomalies
détectées automatiquement : pré-ZD affectée sans carte, tablette sans synchronisation, pré-ZD sans données après N jours,
îlot terminé sans structure, ménages listés hors de 50 à 150 % de l'estimation, structures sans GPS ou hors de la
pré-ZD, doublons, ZD proposée hors de la fourchette de ménages. Elle montre aussi la performance par agent
(ménages par jour). Le tableau de bord affiche le jour N du test, le rythme et la date de fin projetée, avec des
filtres région → district et un export CSV de chaque tableau.

## 5. Modèle de données (PostgreSQL, schéma `public`)

```
regions(code PK, nom, geom, point)
districts(code PK, nom, region_code FK, geom, point)
communes(code PK, nom, district_code FK, milieu, nb_fokontany, nb_zd_prevues, population_projetee (V22), geom MultiPolygon 4326, point Point 4326)
equipes(id PK, code UNIQUE, nom, region_code FK, actif)
utilisateurs(id PK, login UNIQUE, nom, prenom, telephone, email, role, equipe_id FK, region_code FK,
             mot_de_passe BCrypt, actif, csweb_synchro_le, derniere_connexion, cree_le, modifie_le)
jetons_rafraichissement(id PK, jeton_hash UNIQUE, utilisateur_id FK, expire_le, revoque, appareil)
affectations_commune(id PK, commune_code FK, equipe_id FK, affecte_par, affecte_le, UNIQUE(commune, equipe))
pre_zd(code PK 'CCCC_PPP', commune_code FK, numero, population_estimee, menages_estimes,
       equipe_id FK NULL, statut, affecte_par, affecte_le, geom MultiPolygon 4326)
ilots(id PK, pre_zd_code FK, numero, agent_id FK NULL, statut, affecte_par, affecte_le,
      structures_attendues, UNIQUE(pre_zd_code, numero))
paquets_cartes(id PK, type RASTER_PREZD|VECTEUR_COMMUNE|LIMITE_PREZD|LIMITE_ILOT|LIMITE_ILOTS_PREZD|CARTE_COMMUNE|LIMITE_ZD, commune_code, pre_zd_code NULL, ilot_numero NULL, version,
               depot_csweb SANS_OBJET|EN_ATTENTE|DEPOSE|ECHEC, depot_erreur, depose_le (V11 ; index uniques : une version par clé, un seul PUBLIE par clé),
               nom_fichier UNIQUE, taille_octets, md5, sha256, zone_tampon_m, statut BROUILLON|PUBLIE|RETIRE,
               chemin_stockage, chemin_csweb, cree_par, cree_le, publie_par, publie_le, commentaire)
decoupages(id PK, pre_zd_code FK, version, statut SOUMIS|VALIDE|REJETE, soumis_par, soumis_le,
           decide_par, decide_le, commentaire, motif_rejet)
zd(id PK, decoupage_id FK, numero, ilots text[], menages, population)
journal(id PK, horodatage, utilisateur, role, action, objet_type, objet_id, details jsonb, ip, agent_utilisateur)
```

### Fichiers d'une pré-ZD dans CSWeb (convention du 01/12/2026)

Sur l'écran **Paquets de cartes**, chaque pré-ZD a un bouton « Déposer / Remplacer » qui accepte en une fois la carte,
la limite et les limites d'îlots. La plateforme attribue le nom final dans CSWeb et publie aussitôt ; la version
précédente est retirée mais conservée (historique, MD5, SHA-256). `xxxxxxx` = code de la pré-ZD sans tiret bas
(`1101_007` → `1101007`), `zzzz` = numéro d'îlot (règle domaine `NommageCsweb`).

| Fichier déposé | Type | Chemin CSWeb (relatif à `files/`) |
|---|---|---|
| n'importe quel `.mbtiles` (base SQLite vérifiée) | carte raster de la pré-ZD, zone tampon demandée | `map/map_xxxxxxx.mbtiles` |
| `lim_*.geojson` (ou tout `.geojson` sans préfixe `ilot_`) | limite de la pré-ZD (géométrie stockée dans `pre_zd.geom`) | `lim/lim_xxxxxxx.geojson` |
| `ilot_*_zzzz.geojson` | limite d'un îlot (créé s'il n'existe pas ; géométrie dans `ilots.geom`) | `lim/ilot_xxxxxxx_zzzz.geojson` |
| *(généré)* | tous les îlots de la pré-ZD en un seul fichier, une Feature par îlot (`pre_zd`, `code_csweb`, `ilot`) ; régénéré à chaque changement de contour d'îlot (import SIG, dépôt, fichier trouvé dans CSWeb) ; décision du 06/12/2026, un seul téléchargement sur la tablette | `lim/ilots_xxxxxxx.geojson` |
| n'importe quel `.mbtiles` (écran Paquets, carte « Cartes des communes », `POST /api/paquets/commune/{code}`) | carte de la commune (`ccccc` = code de la commune) | `map/map_ccccc.mbtiles` |

Quand le nom du fichier choisi diffère du nom que CSWeb recevra (carte de pré-ZD, limite, îlot, carte de commune), l'écran
affiche un **avertissement rouge** avant la publication (« le fichier sera renommé … : vérifiez que c'est bien celui de
cette pré-ZD / commune »). Le nom d'origine reste consigné dans le commentaire de la version (« Déposé sous le nom … »).

Carte de la commune (03/12/2026) : son absence **n'empêche pas** l'affectation, mais elle est signalée (badge « Carte
map_ccccc absente » dans les communes et l'affectation, tuile et filtre dans Communes, indicateur du tableau de bord,
contrôle `COMMUNE_SANS_CARTE`). Une commune n'a ses intrants complets qu'avec sa carte. En revanche une commune **sans pré-ZD** ne s'affecte pas.

**Fichiers copiés directement dans CSWeb** (05/12/2026, `ServiceRapprochementCsweb`) : en mode `volume`, la plateforme lit
le dossier de fichiers de CSWeb toutes les 10 minutes (`APP_RAPPROCHEMENT_CSWEB_INTERVALLE_MS`) et sur le bouton « Fichiers
déposés dans CSWeb » de l'écran Paquets (`POST /api/paquets/rapprochement`, ADMIN/GEOMATICIEN ; `GET` = dernier résultat).
Un fichier de `map/` ou `lim/` dont le nom suit la convention (`map_ccccc.mbtiles`, `map_cccccppp.mbtiles`,
`lim_cccccppp.geojson`, `ilots_cccccppp.geojson`, `ilot_cccccppp_zzzz.geojson`, `zd_cccccppp_nn.geojson`) est comparé à la version publiée :
même taille et date antérieure au dépôt par la plateforme → rien ; sinon MD5 (mémorisé par taille et date) ; s'il diffère,
il est enregistré comme **nouvelle version déjà déposée** (`creePar = csweb`, `depotCsweb = DEPOSE`, commentaire « Trouvé
dans le dossier de fichiers de CSWeb »), copié dans le stockage de la plateforme avec ses empreintes, la géométrie d'un
GeoJSON mise à jour, et le manifeste de l'équipe republié (les MD5 du manifeste suivent). La ligne de la pré-ZD ou de
la commune se met à jour. Les noms hors convention ou les codes inconnus sont listés comme ignorés, sans erreur.
Chaque indicateur du tableau de bord s'ouvre, au clic, sur la liste des problèmes relevés qui le concernent.
Changer la phase d'une équipe (`PUT /api/equipes/{id}` avec `phase`) renomme les identifiants ZXXXYY de ses membres,
leur donne un nouveau code et remplace leurs comptes CSWeb ; refusé si un agent a déjà des îlots.

La mosaïque vectorielle de la commune (`CCCC_vNN_vect.mbtiles`, `RGPH4/cartes/{CCCC}/`) reste disponible par l'API
historique `POST /api/paquets`. Les écrans Pré-ZD et Paquets font ressortir, par pré-ZD : carte présente ou non,
limite présente ou non, nombre d'îlots avec leur GeoJSON, avec un code couleur (critique = affectée sans carte).

### Comptes web : import en un fichier (12/12/2026, « comme Kairos »)

Les comptes nominatifs (administrateurs, superviseurs national, régional, départemental, contrôleurs, géomaticiens) se
créent un à un (`POST /api/utilisateurs`) ou d'un coup depuis un fichier, à la manière du `team.xlsx` de Kairos :
`POST /api/utilisateurs/import` (ADMIN, page Comptes et profils → Importer un fichier de comptes), CSV
`login;nom;prenom;telephone;email;profil;zone;mot_de_passe`, modèle `GET /api/referentiel/modeles/comptes`. Le profil est
le nom du rôle (ou « régional », « district »…), la zone un code de région ou de district selon le rôle. Un mot de passe
vide est tiré au hasard (`MotDePasseInitial`, 10 caractères ; code à 4 chiffres pour un contrôleur) et renvoyé une seule
fois dans le compte rendu ; l'import est rejouable (login connu = identité, profil et zone mis à jour, mot de passe
seulement s'il est fourni). Les chefs et agents restent créés par le vivier et la composition des équipes.

### Comptes de tablette : login ZXXXYY (convention du 01/12/2026)

Composition des équipes (révisée le 03/12/2026, demande d'Oumar) :
1. **Vivier des agents de terrain** (table `agents_terrain`, partie Équipes) : les personnes recrutées sont importées
   (CSV `nom;prenom;telephone;email;zone;equipe;fonction;matricule`, modèle `GET /api/referentiel/modeles/agents`) ou saisies une à une. La zone
   (code de région ou de district) est facultative ; elle filtre les personnes à la composition et donne la zone de
   l'équipe par défaut. L'import est rejouable (même nom, prénom et téléphone = mise à jour).
2. **Création d'une équipe** (`POST /api/equipes`) : on choisit la phase (`0` formation, `1` terrain), le chef puis les
   agents parmi les personnes disponibles. Le code est attribué (numéro suivant dans la phase, `001`…), le nom de
   l'équipe est celui du chef. Chaque membre reçoit son compte de tablette : login `Z` + `XXX` + `YY` (`00` chef,
   `01`… agents) et mot de passe numérique à **4 chiffres** tiré au hasard, créé dans CSWeb ; le code est conservé (`utilisateurs.mot_de_passe_tablette`, V8) et relisible par l'admin et les superviseurs dans le détail de l'équipe
   (exportable). Règle domaine `IdentifiantsTablette`.
3. **Gestion** : détail d'un membre (`GET /api/equipes/{id}/membres`), ajout d'agents (numéros YY à la suite, jamais
   réemployés), retrait d'un agent (compte supprimé dans la plateforme et CSWeb, la personne redevient disponible ;
   refusé s'il a encore des îlots ; le chef ne se retire pas seul), suppression de l'équipe (refusée tant qu'elle a des
   communes, des pré-ZD ou des îlots). Les chefs et agents ne se créent plus depuis la page Comptes.

## 6. Intégration avec CSWeb Community

1. **Comptes tablette.** À la création d'un chef d'équipe ou d'un agent (ou à un changement de mot de passe),
   l'API obtient un jeton OAuth (`POST /api/token`, compte de service CSWeb) puis crée ou met à jour le compte
   (`POST /api/users`, `PUT /api/users/{login}`). Le chef et l'agent se connectent à l'application CSPro avec
   le même identifiant et le même mot de passe. Le mot de passe en clair n'est jamais stocké par la plateforme.
2. **Cartes et manifestes.** La publication (base) et le dépôt (CSWeb) sont deux étapes distinctes depuis la V7 :
   la transaction métier marque le paquet `PUBLIE` avec `depot_csweb = EN_ATTENTE` et le manifeste de l'équipe à régénérer
   (table `manifestes_equipe`) ; `ServiceDepotCsweb` rejoue la file d'attente **après validation de la transaction**
   (`afterCommit`, en arrière-plan), pendant la requête de dépôt (pour que la réponse dise `DEPOSE` ou `ECHEC`) et toutes les
   minutes (`csweb.relance-ms`). Aucune écriture CSWeb n'a donc lieu dans une transaction PostgreSQL, et un fichier qui n'a pas
   atteint CSWeb ne passe jamais pour distribué. Au dépôt, le fichier est copié dans l'arborescence des fichiers CSWeb :
   `map/map_xxxxxxx.mbtiles`, `lim/lim_xxxxxxx.geojson`, `lim/ilot_xxxxxxx_zzzz.geojson` (mosaïque de commune :
   `RGPH4/cartes/{CCCC}/`). Pour chaque équipe concernée, la plateforme régénère
   `RGPH4/equipes/{CODE_EQUIPE}/manifest.json` : pré-ZD de l'équipe, îlots et agents, carte et limites en vigueur
   (nom, version, taille, MD5, chemin). L'application CSPro du chef lit le manifeste avec `syncfile`, ne télécharge que
   les paquets dont la version a changé, vérifie le MD5, puis relaie aux agents en Bluetooth.
   Deux modes d'écriture : `volume` (volume Docker `csweb_files` partagé, conseillé pour les gros fichiers)
   ou `api` (`PUT /api/files/{chemin}/content` avec `Content-MD5`).
   **Cas CSPro (décision d'Oumar du 05/12/2026 : le mobile ne lit plus le manifeste, tout passe par les dictionnaires
   synchronisés avec l'univers ZXXX).** Au même signal que le manifeste, `ServiceCasCsweb` calcule ce que l'équipe doit
   trouver dans CSWeb (`GenerateurCasEquipe`) et n'écrit que ce qui change (table `cas_csweb`, V21) :
   - **Depuis le 07/12/2026** (décision d'Oumar) : `REF_PREZD_DICT` est synchronisé dans les deux sens. Le chef y saisit la clôture
     de la pré-ZD (`RP_CLOTURE`, `RP_CLOT_DATE` AAMMJJHHMM, `RP_CLOT_PAR`, `RP_CLOT_ILOTS`, `RP_CLOT_UD`, `RP_CLOT_MEN`) ; la plateforme
     relit le cas dans CSWeb avant chaque réécriture et ne remplace que ses propres items (`DictionnairesCarto2027.ITEMS_TABLETTE`).
     Le découpage en ZD se fait **par commune** : `ZD_DICT` (clé `ZD_EQUIPE(4) + ZD_COMMUNE(5) + ZD_NUM(3)`, îlots `ZDI_ILOT` en code
     complet = code CSWeb de la pré-ZD + îlot, une ZD pouvant réunir plusieurs pré-ZD). `ServiceRemonteeTablettes` relit toutes les
     10 minutes (et via `POST /api/systeme/csweb/remontee`) les ZD au statut 2 et les clôtures ; une commune soumise devient un
     découpage (équipe + commune + version = `ZD_VERSION`) à valider, avec ses anomalies (îlots oubliés, inconnus, en double).
     La validation porte `RP_DECOUP`/`RP_DECOUP_V`/`RP_DECOUP_COM` sur chaque pré-ZD de la commune tenue par l'équipe (migration V25).
   - `REF_PREZD_DICT` : un cas par pré-ZD affectée, clé `RP_EQUIPE(4) + RP_PREZD(8)` (= univers ZXXX + code CSWeb de
     la pré-ZD), `RP_STATUT` 1 affectée / 9 retirée, `RP_VERSION` = version de la carte raster publiée, fokontany
     (ceux de la commune qui couvrent au moins 1 % de la pré-ZD) et localités (fokontany par point dans le contour) ;
   - `BATI_DICT` : les bâtis du labo de la pré-ZD (clé … + îlot(5) + numéro(3), latitude/longitude, source 1) ;
   - `AFFECT_DICT` : les lots d'îlots confiés aux agents depuis le bureau (clé … + îlot(5), `AF_SOURCE` 1) ;
   - `EQUIPE_TERRAIN_DICT` : chefs et agents (clé = login), reçus en entier par toutes les tablettes (CX107A vide).
   Décision d'Oumar du 06/12/2026 : plus d'item `*_PHASE` dans les clés, l'item d'équipe sur 4 positions porte l'univers ZXXX (la phase
   est son premier chiffre) ; `GenerateurCasEquipe.identifiants` remplit les identifiants d'après la disposition du .dcf, ce qui laisse la
   chaîne de clé et toutes les positions inchangées.
   Deux rédacteurs peuvent écrire `AFFECT` (bureau et chef d'équipe) : avant le premier envoi d'un cas, la plateforme lit dans CSWeb
   (`GET /dictionaries/{dict}/cases`, en-tête `x-csw-universe`) les cas de même clé déjà présents et reprend leur guid, car CSWeb
   n'identifie un cas que par son guid et un second guid pour la même clé ferait un doublon sur la tablette.
   - `COM_DICT` (cahier commune, demande d'Oumar du 06/12) : posé à l'affectation d'une commune à une équipe (clé équipe ZXXX +
     commune sur 5 : `COM_EQUIPE`, `COM_COMMUNE`), la plateforme ne rédige que ses items de l'enregistrement `COM1` du
     `CAHIER_COMMUNE.dcf` final du 06/12 : `LCOM11` province (d'après le premier chiffre du code, `CodesSig.nomProvince`), `IDREG`/`LCOM12`
     région, `IDDIS`/`LCOM13` district, `IDCOM`/`LCOM14` commune, `COM_POP_PROJ` population projetée (libellés courts, tronqués à 15/20/25/30) ;
     `COM11` à `COM14` et tout ce qui suit `COM_POP_PROJ` sont au chef, qui remplit le reste sur la tablette (synchro BOTH), dont le tableau
     des fokontany `COM2` d'où le mobile tire le cahier fokontany (`CAHIER_FOKONTANY`, clé équipe ZXXX + commune(5) + fokontany(3), que la
     plateforme ne lit ni n'écrit). Si le chef ouvre le cahier avant l'envoi de la plateforme, le mobile crée le cas : son guid est repris
     comme pour `AFFECT`. Dictionnaire « partagé » (`DictionnairesCarto2027.itemsPlateforme`) : à chaque envoi le cas distant est
     relu, seuls ses items dans `COM1` sont réécrits (`DispositionCspro.fusionner`, le reste de COM1 est au chef), l'horloge vectorielle de la tablette est reprise avec
     l'entrée `plateforme` incrémentée, et le cahier n'est jamais supprimé ni renvoyé au retrait (le retrait d'une commune passe par
     `RP_STATUT` 9 de ses pré-ZD). Plus de LOOK_COM/LOOK_FKT : la plateforme ne publie aucun référentiel de lookup.
   Les cas sont écrits au format JSON de CSPro 8 (constat du 06/12/2026 : CSEntry 8.1 refuse le texte 7.x avec « JSON parsing
   error ») : `level-1` = `{"id":{identifiants},"ENREGISTREMENT":{items}}`, tableau pour un enregistrement à plusieurs occurrences,
   nombres pour les numériques, chaînes sans espaces de fin, items à blanc absents (`DispositionCspro`, même forme que
   `SyncCaseV2JsonWriter` de CSPro). Les `.dcf` embarqués dans l'API (`src/main/resources/cspro/`, copies de ceux de CARTO2027)
   donnent les noms, types et largeurs (une valeur trop large est refusée). Les cas sont envoyés par
   `POST /api/dictionaries/{dict}/cases` avec l'appareil `plateforme` et une horloge vectorielle dont la révision monte à chaque
   changement (CSWeb ignore une mise à jour d'horloge inférieure). À la réaffectation ou désaffectation, jamais deux équipes
   actives sur la même pré-ZD (précaution d'Oumar contre les doublons) : le cas REF_PREZD de l'ancienne équipe passe à 9, ses
   cas BATI et AFFECT sont envoyés `deleted`, un membre parti passe « remplacé » (CX106 = 3) ; les cas de la nouvelle équipe
   sont créés ensuite. Les données collectées (ILOT, UD, ZD, cahiers) ne sont jamais touchées. Un dictionnaire inconnu de CSWeb
   est déclaré par la plateforme (`POST /api/dictionaries/`, copie embarquée) avant un second envoi ; un refus laisse les cas
   « à envoyer » avec l'erreur visible (bandeau, `GET /api/equipes/{id}/cas-csweb`), retentés à chaque passe.
3. **Reporting.** Lecture seule de la base de breakout CSWeb (PostgreSQL), à travers une vue
   `v_avancement_ilot(pre_zd_code, ilot_numero, agent_login, structures, menages, derniere_maj)` à créer sur
   les tables du dictionnaire de cartographie quand il sera figé. Tant que la vue n'existe pas, le reporting
   s'appuie sur les statuts tenus dans la plateforme.

## 6 bis. Signalements (sprint G5)

Un signalement (`signalements`, `signalement_commentaires`, migration V13) est un problème relevé par un chef d'équipe, un
agent, un contrôleur ou le central : catégorie (carte absente, carte illisible, limite erronée, localité manquante, tablette,
synchronisation, autre), titre, description, commune, pré-ZD, équipe, photo facultative (JPEG/PNG/WebP, 5 Mo, stockée sous
`stockage/signalements/`). Le responsable est déduit de la catégorie (labo SIG, cellule carto, informatique) et modifiable ;
le statut suit à traiter → en cours → résolu / rejeté, une réponse étant exigée pour clore. Périmètre : l'équipe pour le chef
et l'agent, le territoire pour les superviseurs et le contrôleur, tout pour le national et le géomaticien. Le traitement est
réservé aux profils d'encadrement ; tout le monde peut commenter ce qu'il voit. Journal : `SIGNALEMENT_CREE`,
`SIGNALEMENT_TRAITE`, `SIGNALEMENT_COMMENTE`. API : `/api/signalements` (liste filtrée, `POST`, `GET/PATCH /{id}`,
`POST /{id}/commentaires`, `POST|GET /{id}/photo`, `GET /synthese`).

## 6 ter. ZD validées : exports et retour vers les tablettes (sprints G11, G12)

Une ZD est la réunion des îlots qu'un découpage validé lui attribue ; sa géométrie est l'union des limites d'îlots
importées (`ST_Union`). À la validation d'un découpage, `ServiceZd.publierLimites` publie la limite de chaque ZD comme
fichier `lim/zd_<pré-ZD CSWeb>_<ZD>.geojson` (type de paquet `LIMITE_ZD`, migration V15, même circuit que les autres
fichiers : version, empreintes, dépôt CSWeb, manifeste d'équipe sous `pre_zd[].zds[]`). Pour le labo SIG, `/api/zd`
donne la synthèse et les exports : GeoJSON (`export.geojson`), shapefile (`export.zip`, écrit sans bibliothèque SIG
par `EcrivainShapefile` : polygones, DBF UTF-8, WGS 84) et table de correspondance pré-ZD → ZD → îlot
(`correspondance.csv`), limités au périmètre de l'utilisateur et à la dernière version validée de chaque pré-ZD.
Écran : menu Contrôle qualité → ZD validées. Journal : `ZD_EXPORTEES`, et `DECOUPAGE_VALIDE` porte les ZD dont la limite a été publiée.

## 6 quater. Export des structures et ménages (sprint G13)

`ServiceExportStructures` assemble, à partir du port `FournisseurConcessions` (breakout CSWeb, bâtis SIG ou
démonstration), les structures relevées de toutes les pré-ZD du périmètre de l'utilisateur, enrichies de la région, du
district et de la commune, avec filtre emboîté région / district / commune et période de relevé (dates locales
`du`/`au`, fuseau `app.alertes.metier.fuseau`). `/api/exports/structures` donne la synthèse (structures, ménages,
personnes, répartition par type, sources), `export.csv` le tableau (séparateur `;`, BOM UTF-8, 25 colonnes) et
`export.geojson` un point par structure avec les mêmes attributs. Réservé aux superviseurs (national, régional,
départemental) et à l'admin. Écran : menu Export des structures. Journal : `STRUCTURES_EXPORTEES`.

## 6 quinquies. Clôture de la phase de formation (sprint G4)

Les logins de tablette portent la phase (0 formation, 1 terrain). Quand la formation est finie, l'admin clôt la phase 0
(`POST /api/phases/formation/clore`, bouton « Clore la phase 0 » du menu Équipes, précédé de l'aperçu
`GET /api/phases/formation`) : `ServiceCloturePhase` archive en JSON (`archives/phase0_<horodatage>.json` dans le
stockage) les équipes de formation, leurs membres, communes, pré-ZD, îlots et découpages, puis libère les communes,
pré-ZD (`A_AFFECTER`) et îlots (`A_FAIRE`, sans agent), efface les découpages d'exercice, supprime les comptes de tablette
(plateforme et CSWeb, personnes rendues au vivier) et les équipes, et journalise `PHASE_FORMATION_CLOSE`. Les équipes de
terrain ne sont pas touchées ; les fichiers de cartes publiés restent en place.

## 6 sexies. Localités attendues par pré-ZD (sprint G3)

Réponse au manque relevé par le PIGOR (« absence de listes de localités ») : la table `localites` (migration V16) porte,
par pré-ZD, les villages, hameaux ou quartiers que l'agent doit trouver (nom, type, ménages estimés, position
facultative, source SAISIE / IMPORT / SIG). `ServiceLocalites` offre la saisie (liste remplacée,
`PUT /api/pre-zd/{code}/localites`), l'import CSV (`POST /api/localites/import`, modèle `modeles/localites`, la liste de
chaque pré-ZD présente dans le fichier est remplacée) et la proposition depuis le SIG (fokontany dont le contour croise
la pré-ZD, `GET …/localites/proposition`). Lecture pour tous les profils du périmètre (dont le chef), modification pour le
central et le géomaticien. Le manifeste d'équipe reprend la liste sous `pre_zd[].localites[]` et est republié à chaque
changement. Écran : colonne Localités du menu Affectation des pré-ZD (volet de saisie, bouton « Proposer depuis le
SIG ») et bouton « Importer des localités ». Journal : `LOCALITES_MODIFIEES`, `LOCALITES_IMPORTEES`.

## 6 septies. Suivi du matériel (sprint G2)

Registre des équipements (migration V17 : `equipements`, `mouvements_equipement`) : tablettes, power banks, GPS, cartes
SIM, chargeurs, avec numéro de série unique, modèle, identifiant d'appareil (le « device » que CSWeb enregistre à chaque
synchronisation, pour retrouver une tablette depuis le menu Appareils), état (en stock, remis, en panne, perdu, retiré)
et détenteur du moment (personne du vivier et/ou équipe). `ServiceMateriel` applique les mouvements (remise, retour,
panne, réparation, perte, retrait) avec leurs règles d'état, tient l'historique, importe le CSV
`type;numero_serie;modele;identifiant_appareil;zone` (modèle `modeles/materiel`) et limite la vue à la zone de
l'équipement (région / district, mise à jour à la remise). `/api/materiel` : lecture pour les superviseurs et le
contrôleur, gestion pour les superviseurs. Écran : menu Matériel (tuiles par état, filtres, mouvements, historique,
import) ; le menu Appareils renvoie vers la tablette du registre. Journal : `EQUIPEMENT_CREE`, `EQUIPEMENT_MODIFIE`,
`EQUIPEMENT_MOUVEMENT`, `MATERIEL_IMPORTE`.

## 6 octies. Visites de contrôle (sprint G10)

Le contrôleur (ou un superviseur) consigne ses visites de terrain dans la fiche équipe (table `visites_controle`,
migration V18) : date, pré-ZD visitée, îlots vérifiés sur la carte (contrôlés contre les îlots importés), structures
recomptées, conformité, constats et recommandations. `/api/visites` : lecture pour tout le périmètre, chef d'équipe
compris ; création par le contrôleur et les superviseurs ; modification ou suppression par l'auteur ou l'admin.
Journal : `VISITE_CREEE`, `VISITE_MODIFIEE`, `VISITE_SUPPRIMEE`. La saisie depuis la tablette passera par l'application
CSPro du contrôleur quand elle existera ; le web suffit pour le pilote.

## 7. Sécurité

- HTTPS de bout en bout (Nginx, TLS 1.2+, HSTS). Certificat de l'INSTAT ou Let's Encrypt ; certificat
  auto-signé généré au premier démarrage pour les tests.
- Comptes nominatifs uniquement, BCrypt, jeton d'accès court (30 min, HS256 avec émetteur et audience, `JWT_SECRET` d'au
  moins 32 caractères sinon l'API refuse de démarrer) et jeton de rafraichissement révocable, à usage unique.
- Dans le navigateur, le jeton d'accès ne vit qu'en mémoire ; le jeton de rafraichissement est un cookie `HttpOnly`,
  `Secure`, `SameSite=Strict` limité à `/api/auth` (rien dans `localStorage`). La session est reprise au rechargement par
  `POST /api/auth/refresh` ; les scripts et tests passent le jeton dans le corps de la requête.
- Devinette de mots de passe : Nginx limite `/api/auth/login` et `/api/auth/refresh` par adresse (`LIMITE_AUTH`, rafale
  `LIMITE_AUTH_RAFALE`) et l'API bloque 15 minutes (429) un login ou une adresse après 10 échecs
  (`CompteurEchecsConnexion`, en mémoire : une instance d'API).
- En-têtes Nginx : HSTS avec sous-domaines, CSP (même origine, fonds de carte externes en https, workers MapLibre en
  blob), `Referrer-Policy`, `Permissions-Policy`, `X-Frame-Options`, `X-Content-Type-Options`. Swagger et `/api-docs`
  désactivés sauf `SWAGGER_ACTIF=true`.
- Fichiers reçus : dossier SIG lu entrée par entrée avec plafonds (500 entrées, 400 Mo décompressés, taux de
  compression 1:200 au plus) ; MBTiles ouverts en lecture seule et refusés sans les tables `metadata` et `tiles` ;
  dépôt refusé (507) s'il laisserait moins de 512 Mo libres sur le volume des paquets ; périmètre vérifié avant tout dépôt.
- Aucune valeur par défaut sensible : `APP_DEMO=true` exige `APP_DEMO_MOT_DE_PASSE`.
- Contrôle des droits à chaque requête : rôle **et** périmètre (équipe, district, région).
- Journal non modifiable de toutes les actions d'écriture et des connexions (réussies ou non), consultable
  par ADMIN et SUPERVISEUR_NATIONAL.
- Côté tablettes (application CSPro, hors plateforme) : login et mot de passe dans l'application, données en
  `.csdbe` chiffré, MDM, appairage Bluetooth limité au chef d'équipe.
- Secrets dans `.env` (jamais dans le dépôt), base et Redis non exposés hors du réseau Docker.

## 8. Carte de situation (reporting cartographique en cascade)

Régions → districts → communes → pré-ZD → concessions → fiche d'une concession (demande du 02/12/2026).

- `infrastructure/seed/AmorcageReferentiel` : au premier démarrage, charge la liste INSTAT des communes et les contours COD-AB
  embarqués dans `src/main/resources/referentiel/` (rapprochement documenté dans `docs/donnees/cod_ab/`) ; régions et districts
  = fusion des communes. Désactivable par `APP_REFERENTIEL_CHARGER=false` (scénario de bout en bout, qui teste l'import).

- `domain/service/SituationCarte` : règles de situation d'une unité (non affectée, partiellement affectée, affectée sans données, en cours,
  terminée) et taux d'avancement, sans dépendance technique.
- `application/service/ServiceCarte` : un niveau = ses unités (indicateurs agrégés depuis les pré-ZD visibles par le
  profil) + contours GeoJSON simplifiés par PostGIS ; tableau de bord d'une pré-ZD (répartitions par type, agent,
  îlot, jour) ; fiche concession ; tuiles du fond raster lues dans le MBTiles publié (`LecteurMbtiles`, SQLite).
- `application/port/FournisseurConcessions` : port vers les concessions ; `infrastructure/carte/FournisseurConcessionsCsweb`
  lit les tables du breakout UD/LOC (`SourcesReporting`, requêtes `RequetesBreakoutCarto2027`), sinon `ConcessionsDemo` (points générés dans les
  contours, mode démo), sinon rien.
- `presentation/controller/ControleurCarte` : `GET /api/carte/{regions|districts|communes|pre-zd}`,
  `/api/carte/pre-zd/{code}` (tableau), `/concessions` (GeoJSON), `/concessions/{cle}` (fiche), `/fond` et
  `/tuiles/{z}/{x}/{y}`. Rôles : ADMIN, NATIONAL, REGIONAL, DEPARTEMENTAL, CONTROLEUR, filtrés par périmètre.
- Migration V4 : colonne `geom` sur `regions` et `districts`, recalculée (ST_Union) à chaque import de communes.
- UI : `app/(app)/carte` (cascade, MapLibre GL, couleur = situation, clic = descente) et
  `app/(app)/carte/pre-zd/[code]` (tableau de bord, points, fond MBTiles, fiche au clic).

**Liste nationale des communes (V6).** L'import CSV des communes accepte `longitude;latitude;nb_fokontany;nb_zd` : le point
sert de position sur la carte tant que la commune n'a pas de contour (`COALESCE(geom, point)` dans `ServiceCarte.geojson`), les
points des districts et des régions sont les centroïdes des points inférieurs (`Amorcage.recalculerPoints`). Tous les niveaux
listent toutes les unités du périmètre ; une unité sans pré-ZD chargée a la situation `SANS_DECOUPAGE` et porte ses ZD prévues
(`zdPrevues`). Dans l'interface, une unité en point est un cercle de la couleur de sa situation (couche `unites-points`).

## 9. Dossier SIG d'une commune

- `infrastructure/sig/LecteurShapefile` et `LecteurDbf` : lecture des shapefiles (points, polygones, attributs) sans dépendance ;
  la validité et l'union des géométries sont confiées à PostGIS (`ST_MakeValid`, `ST_CollectionExtract`).
- `domain/service/CodesSig` : correspondance des codes du labo (C_COM_N, C_ZDR, LILOT/EXT, CODEBATI, MILIEU) avec ceux de la plateforme.
- `application/service/ServiceImportSig` : un zip → région, district, commune, fokontany (table `fokontany`), pré-ZD, îlots, bâtis
  (table `batiments`, migration V5), recalcul des contours supérieurs, publication des limites via `ServiceFichiersPreZd.publierContenu`
  (même circuit qu'un dépôt manuel : versions, empreintes, CSWeb, manifeste).
- `infrastructure/carte/ConcessionsSig` : les bâtis servent de concessions « test » à la carte de situation tant que le breakout
  n'est pas branché (priorité : breakout > bâtis SIG > démonstration). Le tableau de bord d'une pré-ZD porte `source`.
- Route : `POST /api/referentiel/import/sig-commune` (ADMIN, NATIONAL) ; modèle `GET /api/referentiel/modeles/sig-commune`.
- Scripts `deploy/scripts/charger-commune.{ps1,sh}` : import du zip puis dépôt des MBTiles d'un dossier.

## 10. Arborescence du dépôt

```
api/      Spring Boot (Maven) ; src/test : unitaires et intégration PostGIS (Testcontainers)
ui/       Next.js (pnpm) ; tests/ : Vitest + Testing Library
deploy/   docker-compose.yml, nginx/, .env.example, scripts de chargement
tests/e2e Scénario de bout en bout (e2e.py, CSWeb simulé, données SIG de test) rejoué par la CI
docs/     ce document, guide de déploiement, SPRINT_G_FONCTIONNALITES.md (fonctionnalités à planifier)
.github/  workflows/ci.yml : API, interface, bout en bout
```

**Couches et ports (sprint F de la revue du 04/12/2026).** La couche `application` ne dépend de l'infrastructure qu'à travers
des ports (`application/port`) :

| Port | Rôle | Implémentation |
|---|---|---|
| `UtilisateurCourant` | utilisateur connecté (`dto/UtilisateurSession` : id, login, rôle, équipe, région, district) | `infrastructure/security/CourantSpring` (contexte Spring Security) |
| `StockageFichiers` | volume local des fichiers reçus | `infrastructure/config/StockageProperties` (`APP_STOCKAGE_DOSSIER`) |
| `PasserelleCsweb` | fichiers et comptes CSWeb | `infrastructure/csweb/ClientCsweb` (API CSWeb ou volume partagé) |
| `SourceAvancement` | breakout et historique de synchronisation (`dto/LigneBreakout`, `LigneJour`) | `infrastructure/config/SourcesReporting` (JDBC lecture seule) |
| `FournisseurConcessions` | concessions de la carte de situation (`dto/LigneConcession`) | `FournisseurConcessionsCsweb`, `ConcessionsSig`, `ConcessionsDemo` |

Trois services gardent volontairement un import d'infrastructure, documenté ici plutôt que masqué derrière un port sans
second usage : `ServiceAuth` (JWT et `AuthenticationManager` Spring), `ServiceImportSig` (lecteur de shapefiles et
amorçage des contours) et `ServiceCarte` (lecture des tuiles MBTiles). Le journal (`ServiceJournal.tracer`) attend la
validation de la transaction en cours avant d'écrire : une action annulée ne laisse pas de trace trompeuse ; les échecs
de connexion (`tracerPour`) sont écrits immédiatement dans leur propre transaction.

## 11. Tests

- **Domaine** (pur) : codes du labo SIG, nommage CSWeb, situation de carte, identifiants de tablette.
- **Application** (Mockito, utilisateur placé dans le contexte de sécurité) : périmètre par rôle, publication des paquets
  (jamais d'écriture CSWeb dans la transaction), file de dépôt CSWeb (attente, dépôt, échec, relance).
- **Intégration** (Testcontainers, `postgis/postgis:16-3.4-alpine`) : migrations V1 à V11 sur base vierge, index uniques des
  paquets, recalcul des points ; démarrage complet de l'application avec le jeu de démonstration et circuit de publication sans CSWeb.
- **Interface** (Vitest, jsdom) : intercepteur 401 (un seul rafraîchissement, session gardée sur panne serveur), AuthProvider,
  emprise GeoJSON, composants communs.
- **Bout en bout** (`tests/e2e/e2e.py`) : plus de 170 contrôles sur la pile Docker complète, CSWeb simulé.

## Évaluation QCM de la formation (16/12/2026)

L'agent passe l'épreuve sur la tablette (appli CSPro `CARTO_EVAL`, dictionnaire `EVAL_DICT`, clé `EV_EQUIPE` a4 + `EV_MATRICULE` a6,
`EV_LOGIN` = compte utilisé, `0999YY` = compte démo). À la synchronisation, le cas remonte dans CSWeb ; la plateforme le relit toutes
les 10 minutes, univers par univers (toutes les équipes et `0999`), ou à la demande (`POST /api/evaluations/lire`), puis rattache
la note à la personne du vivier qui porte ce matricule (`agents_terrain.matricule`, saisi ou importé, unique). Une note qui ne trouve
personne est « à retrouver » : un coordonnateur la rattache à la main (`PUT /api/evaluations/{id}/agent`, en donnant au besoin le
matricule saisi à l'agent), comme find_mark / assign_mark de l'appli superviseur du Niger ; ce choix n'est jamais remplacé par la
relecture. Page **Évaluation QCM** (permission `evaluations.lire`, rattachement `evaluations.rattacher`) : notes par agent, par
équipe et à retrouver ; seuil de réussite 50 %. Le dictionnaire `EVAL_DICT` est déclaré dans CSWeb à partir du `.dcf` du mobile.

Détail par question (17/12/2026) : les résultats ne se voient que sur la plateforme (pas sur la tablette du chef) ; l'épreuve est
envoyée directement à CSWeb par internet. Chaque occurrence de `EV_QUESTION` (`EV_Q_ID` n° de la banque, `EV_REPONSE` 1-4,
`EV_ATTENDU`, `EV_NOTE_Q`) est gardée dans `evaluations_qcm.reponses` (jsonb, V33). Le texte vient de la banque importée
(`qcm_questions`, `POST /api/evaluations/banque`, permission `evaluations.banque`) : le classeur `banque_qcm.xlsx` du mobile tel quel
ou un CSV (modèle `GET /api/referentiel/modeles/qcm`). Détail d'une note : `GET /api/evaluations/{id}` ; réussite par question :
`GET /api/evaluations/questions`.
