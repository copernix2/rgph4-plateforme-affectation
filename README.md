# RGPH-4 Madagascar : plateforme d'affectation et de reporting

Outil web de l'INSTAT pour la cartographie censitaire numérique du RGPH-4 :

- **affectation hiérarchique** : communes et pré-ZD aux équipes (central, superviseurs), lots d'îlots aux agents
  (chef d'équipe), découpage final en ZD par le chef puis validation centrale ;
- **fichiers de cartes par pré-ZD** : carte raster avec zone tampon, limite GeoJSON et limites d'îlots, déposés
  depuis l'écran Paquets et publiés dans CSWeb sous `files/map/map_xxxxxxx.mbtiles`, `files/lim/lim_xxxxxxx.geojson`
  et `files/lim/ilot_xxxxxxx_zzzz.geojson`, versionnés et contrôlés (MD5, SHA-256) ;
- **import des équipes, chefs et agents** avec logins tablette `ZXXXYY` et mots de passe générés, créés dans CSWeb ;
- **reporting** par équipe et par agent, alimenté par le breakout CSWeb ;
- **dossier SIG d'une commune** importé en un zip (shapefiles du labo : commune, fokontany, pré-ZD, îlots, bâtis), limites publiées dans CSWeb ;
- **carte de situation** en cascade : régions → districts → communes → pré-ZD → concessions relevées → fiche ;
- **sécurité** : HTTPS, comptes nominatifs et rôles, journal en ajout seul.

Les tablettes se synchronisent avec **CSWeb Community** : la plateforme y crée les comptes des chefs et des agents,
y dépose les cartes et un manifeste par équipe que l'application CSPro lit avec `syncfile`.

## Pile

Même pile que Nujum : API Java 21 / Spring Boot 3.5 (Spring Security + JWT, Flyway, PostgreSQL 16 + PostGIS, Redis),
interface Next.js 16 / React 19 / Tailwind 4 / shadcn/ui, Nginx en frontal, le tout en conteneurs Docker.

```
api/      API Spring Boot (domain / application / infrastructure / presentation)
ui/       interface Next.js
deploy/   docker compose, Nginx, variables d'environnement
docs/     ARCHITECTURE.md (cadrage), DEPLOIEMENT.md (mise en service)
```

## Démarrage rapide (démonstration)

```bash
cd deploy
cp .env.example .env      # renseigner les mots de passe, APP_DEMO=true pour le jeu fictif
docker compose up -d --build
```

Puis `https://localhost` (certificat auto-signé). Avec `APP_DEMO=true`, comptes fictifs `national.demo`,
`regional.demo`, `departemental.demo`, `controleur.demo`, `chef1.demo`, `agent11.demo`… (mot de passe `APP_DEMO_MOT_DE_PASSE`, `Demo2026!` par défaut).

Mise en service sur le serveur avec CSWeb Community : voir [docs/DEPLOIEMENT.md](docs/DEPLOIEMENT.md).

## Développement

```bash
cd api && ./mvnw spring-boot:run       # nécessite PostgreSQL/PostGIS et Redis (variables de application.properties)
cd ui  && pnpm install && pnpm dev     # NEXT_PUBLIC_API_URL=http://localhost:8080
```

## Tests

```bash
cd api && mvn test                      # unitaires (Mockito) + intégration PostGIS (Testcontainers : Docker requis)
cd ui  && pnpm lint && pnpm typecheck && pnpm test   # ESLint, TypeScript, Vitest + Testing Library
python3 tests/e2e/e2e.py                # scénario de bout en bout contre une pile de test (voir tests/e2e/README.md)
```

La CI GitHub (`.github/workflows/ci.yml`) rejoue ces trois volets à chaque poussée ; la pile de bout en bout y est construite
avec un CSWeb simulé.
