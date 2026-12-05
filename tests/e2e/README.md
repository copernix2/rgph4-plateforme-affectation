# Scénario de bout en bout

`e2e.py` rejoue, contre une pile complète (Nginx, interface, API, PostGIS, Redis, CSWeb simulé), le parcours d'un test de
cartographie : connexion de chaque profil, affectation des communes et des pré-ZD, dépôt et publication des paquets, dossier SIG
de Masindray et du 5e arrondissement (`donnees/`), liste nationale des communes, découpages, comptes de tablette, carte en cascade,
contrôles, état du système. Plus de 170 contrôles ; un échec fait sortir avec le code 1.

La CI (`.github/workflows/ci.yml`, tâche `e2e`) le lance à chaque poussée. À la main, contre une pile de test vierge (le scénario
n'est pas rejouable sans `down -v`, car il crée des données) :

```bash
docker network create csweb-community_csweb-network ; docker volume create csweb-community_csweb_files
cp tests/e2e/env.e2e deploy/.env        # jamais sur un serveur réel : ce fichier écrase deploy/.env
docker compose --project-directory deploy -f deploy/docker-compose.yml -f deploy/docker-compose.csweb.yml -f tests/e2e/docker-compose.e2e.yml up -d --build
E2E_URL=https://localhost:8443 python3 tests/e2e/e2e.py
```

`mock_csweb.py` simule l'API de CSWeb Community pour le jeton OAuth et les comptes de tablette ; les cartes, limites et
manifestes sont écrits par l'API dans le volume partagé, comme en production (mode `volume`).
