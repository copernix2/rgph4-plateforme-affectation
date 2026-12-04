#!/usr/bin/env bash
# Restauration de la plateforme RGPH-4 depuis un dossier produit par sauvegarder.sh (sprint G14).
#   bash deploy/scripts/restaurer.sh /opt/rgph4/sauvegardes/20261204_023000 [--csweb]
# Remplace la base et les fichiers de la plateforme (l'API est arrêtée pendant l'opération). Avec --csweb, restaure aussi
# les bases CSWeb (MySQL et breakout) depuis le même dossier. SAUVEGARDE_CLE doit être posée si les archives sont chiffrées.
# Test de restauration conseillé chaque mois sur une machine de secours : installer la plateforme, puis ce script.
set -euo pipefail
SRC="${1:?dossier de sauvegarde}"; shift || true
AVEC_CSWEB=0; [ "${1:-}" = "--csweb" ] && AVEC_CSWEB=1
DEPLOY_DIR="$(cd "$(dirname "$0")/.." && pwd)"
[ -f "$DEPLOY_DIR/sauvegarde.env" ] && set -a && . "$DEPLOY_DIR/sauvegarde.env" && set +a
CLE="${SAUVEGARDE_CLE:-}"; export CLE
cd "$DEPLOY_DIR"; set -a; . ./.env; set +a
COMPOSE=(docker compose -f docker-compose.yml); [ -f docker-compose.csweb.yml ] && COMPOSE+=(-f docker-compose.csweb.yml)

# Lit une archive (chiffrée ou non) vers la sortie standard.
ouvrir() {
  local base="$1"
  if [ -f "$base.gz.enc" ]; then [ -n "$CLE" ] || { echo "Archive chiffrée : SAUVEGARDE_CLE manquante" >&2; exit 2; }
    openssl enc -d -aes-256-cbc -pbkdf2 -pass env:CLE -in "$base.gz.enc" | gunzip -c
  elif [ -f "$base.gz" ]; then gunzip -c "$base.gz"
  else echo "Archive absente : $base" >&2; return 1; fi
}

echo "== Arrêt de l'API"; "${COMPOSE[@]}" stop api
echo "== Base de la plateforme"
ouvrir "$SRC/plateforme_postgres.sql" | "${COMPOSE[@]}" exec -T postgis psql -q -U "${POSTGRES_USER:-rgph4}" -d "${POSTGRES_DB:-rgph4}" -v ON_ERROR_STOP=0 >/dev/null
echo "== Fichiers de la plateforme"
"${COMPOSE[@]}" run --rm --no-deps --entrypoint sh api -c 'rm -rf /app/paquets/* /app/paquets/.sauvegarde.json' 2>/dev/null || true
ouvrir "$SRC/plateforme_fichiers.tar" | "${COMPOSE[@]}" run --rm --no-deps -T --entrypoint sh api -c 'tar -C /app -xf -'
echo "== Redémarrage de l'API"; "${COMPOSE[@]}" up -d api

if [ $AVEC_CSWEB = 1 ]; then
  CSWEB_DIR="${SAUVEGARDE_CSWEB_DIR:-/opt/rgph4/csweb-community}"
  ( cd "$CSWEB_DIR"; set -a; . ./.env; set +a
    echo "== CSWeb MySQL"; ouvrir "$SRC/csweb_mysql.sql" | docker compose exec -T mysql sh -c 'exec mysql -uroot -p"$MYSQL_ROOT_PASSWORD"'
    if [ -f "$SRC/csweb_breakout.sql.gz" ] || [ -f "$SRC/csweb_breakout.sql.gz.enc" ]; then
      echo "== CSWeb breakout"; ouvrir "$SRC/csweb_breakout.sql" | docker compose exec -T postgres sh -c 'exec psql -q -U "$POSTGRES_USER" -d postgres' >/dev/null; fi
    if [ -f "$SRC/csweb_fichiers.tar.gz" ] || [ -f "$SRC/csweb_fichiers.tar.gz.enc" ]; then
      echo "== CSWeb fichiers"; ouvrir "$SRC/csweb_fichiers.tar" | docker compose exec -T csweb tar -C /var/www/html -xf -; fi
    docker compose restart csweb )
fi
echo "Restauration terminée depuis $SRC. Vérifier : connexion à la plateforme, page Paquets, /api/systeme/etat."
