#!/usr/bin/env bash
# Sauvegarde quotidienne de la plateforme RGPH-4 (sprint G14) : base PostgreSQL, fichiers (paquets de cartes), bases CSWeb,
# chiffrée puis copiée hors du serveur. Rejouable à la main : bash deploy/scripts/sauvegarder.sh
#
# Réglages (variables d'environnement, ou fichier deploy/sauvegarde.env) :
#   SAUVEGARDE_DOSSIER          dossier local des archives            (défaut : /opt/rgph4/sauvegardes)
#   SAUVEGARDE_DESTINATION      copie hors site : user@hote:/chemin (scp/rsync) ou rclone:remote:chemin ; vide = locale seulement
#   SAUVEGARDE_CLE              phrase de chiffrement (openssl aes-256) ; vide = archives en clair (déconseillé hors site)
#   SAUVEGARDE_RETENTION_JOURS  archives gardées (défaut : 14)
#   SAUVEGARDE_CSWEB_DIR        dossier du compose CSWeb Community (défaut : /opt/rgph4/csweb-community ; vide = ignoré)
# À la fin, l'état est écrit dans le conteneur api (/app/paquets/.sauvegarde.json) : l'interface et la sonde le lisent.
set -uo pipefail
DEPLOY_DIR="$(cd "$(dirname "$0")/.." && pwd)"
[ -f "$DEPLOY_DIR/sauvegarde.env" ] && set -a && . "$DEPLOY_DIR/sauvegarde.env" && set +a
DOSSIER="${SAUVEGARDE_DOSSIER:-/opt/rgph4/sauvegardes}"
DESTINATION="${SAUVEGARDE_DESTINATION:-}"
CLE="${SAUVEGARDE_CLE:-}"
RETENTION="${SAUVEGARDE_RETENTION_JOURS:-14}"
CSWEB_DIR="${SAUVEGARDE_CSWEB_DIR:-/opt/rgph4/csweb-community}"
HORODATAGE="$(date +%Y%m%d_%H%M%S)"
CIBLE="$DOSSIER/$HORODATAGE"
JOURNAL=()
OK=1
mkdir -p "$CIBLE"
cd "$DEPLOY_DIR"
COMPOSE=(docker compose -f docker-compose.yml)
[ -f docker-compose.csweb.yml ] && COMPOSE+=(-f docker-compose.csweb.yml)
set -a; . ./.env; set +a

note() { echo "[$(date '+%H:%M:%S')] $*"; JOURNAL+=("$*"); }
echec() { note "ÉCHEC : $*"; OK=0; }

# Chiffre (si une clé est donnée) puis compresse le flux reçu sur l'entrée standard vers le fichier donné.
emballer() {
  local sortie="$1"
  if [ -n "$CLE" ]; then gzip -c | openssl enc -aes-256-cbc -pbkdf2 -salt -pass env:CLE -out "$sortie.gz.enc" && echo "$sortie.gz.enc"
  else gzip -c > "$sortie.gz" && echo "$sortie.gz"; fi
}
export CLE

# 1. Base de la plateforme (format SQL avec DROP, restaurable par psql)
if f=$("${COMPOSE[@]}" exec -T postgis pg_dump -U "${POSTGRES_USER:-rgph4}" --clean --if-exists "${POSTGRES_DB:-rgph4}" | emballer "$CIBLE/plateforme_postgres.sql"); then
  note "base plateforme : $(du -h "$f" | cut -f1)"
else echec "pg_dump de la base plateforme"; fi

# 2. Fichiers reçus (paquets de cartes, limites, cartes de commune), tels que stockés par l'API
if f=$("${COMPOSE[@]}" exec -T api tar -C /app -cf - paquets | emballer "$CIBLE/plateforme_fichiers.tar"); then
  note "fichiers de la plateforme : $(du -h "$f" | cut -f1)"
else echec "archive des fichiers de la plateforme"; fi

# 3. CSWeb Community (métadonnées MySQL, breakout PostgreSQL, fichiers synchronisés), si le compose est présent
if [ -n "$CSWEB_DIR" ] && [ -f "$CSWEB_DIR/docker-compose.yml" ]; then
  ( cd "$CSWEB_DIR"; unset COMPOSE_FILE COMPOSE_PROJECT_NAME; set -a; . ./.env 2>/dev/null; set +a
    if f=$(docker compose exec -T mysql sh -c 'exec mysqldump --single-transaction --routines -uroot -p"$MYSQL_ROOT_PASSWORD" --all-databases' | emballer "$CIBLE/csweb_mysql.sql"); then
      note "CSWeb MySQL : $(du -h "$f" | cut -f1)"; else echec "mysqldump CSWeb"; fi
    if docker compose ps --services 2>/dev/null | grep -qx postgres; then
      if f=$(docker compose exec -T postgres sh -c 'exec pg_dumpall -U "$POSTGRES_USER"' | emballer "$CIBLE/csweb_breakout.sql"); then
        note "CSWeb breakout : $(du -h "$f" | cut -f1)"; else echec "pg_dumpall du breakout CSWeb"; fi
    fi
    if f=$(docker compose exec -T csweb tar -C /var/www/html -cf - files 2>/dev/null | emballer "$CIBLE/csweb_fichiers.tar"); then
      note "CSWeb fichiers : $(du -h "$f" | cut -f1)"; else note "fichiers CSWeb non archivés (dossier files absent ?)"; fi
  ) || true
else
  note "CSWeb ignoré (pas de compose dans ${CSWEB_DIR:-<vide>})"
fi

# 4. Copie hors site
TAILLE=$(du -sh "$CIBLE" | cut -f1)
if [ -n "$DESTINATION" ]; then
  case "$DESTINATION" in
    rclone:*) if rclone copy "$CIBLE" "${DESTINATION#rclone:}/$HORODATAGE" && rclone delete --min-age "${RETENTION}d" "${DESTINATION#rclone:}" 2>/dev/null; then note "copie hors site (rclone) : $TAILLE"; else echec "copie rclone vers $DESTINATION"; fi ;;
    *) HOTE="${DESTINATION%%:*}"; CHEMIN="${DESTINATION#*:}"
       if command -v rsync >/dev/null && rsync -a --quiet "$CIBLE" "$DESTINATION/" 2>/dev/null || scp -rq "$CIBLE" "$DESTINATION/"; then
         note "copie hors site ($HOTE) : $TAILLE"
         ssh -o BatchMode=yes "$HOTE" "find '$CHEMIN' -mindepth 1 -maxdepth 1 -type d -mtime +$RETENTION -exec rm -rf {} +" 2>/dev/null || true
       else echec "copie vers $DESTINATION (clé SSH autorisée ?)"; fi ;;
  esac
else
  note "AVERTISSEMENT : aucune destination hors site (SAUVEGARDE_DESTINATION vide) : la sauvegarde reste sur ce serveur"
fi
[ -z "$CLE" ] && note "AVERTISSEMENT : archives non chiffrées (SAUVEGARDE_CLE vide)"

# 5. Rotation locale
find "$DOSSIER" -mindepth 1 -maxdepth 1 -type d -mtime +"$RETENTION" -exec rm -rf {} + 2>/dev/null || true

# 6. État lu par l'API (interface, sonde, alertes)
MSG=$(printf '%s\n' "${JOURNAL[@]}" | python3 -c 'import json,sys; print(json.dumps(sys.stdin.read().strip()))' 2>/dev/null || echo '""')
ETAT=$(cat <<JSON
{"date":"$(date -u +%Y-%m-%dT%H:%M:%SZ)","ok":$([ $OK = 1 ] && echo true || echo false),"taille":"$TAILLE","dossier":"$CIBLE",
 "horsSite":$([ -n "$DESTINATION" ] && echo true || echo false),"chiffree":$([ -n "$CLE" ] && echo true || echo false),"message":$MSG}
JSON
)
printf '%s' "$ETAT" | "${COMPOSE[@]}" exec -T api sh -c 'cat > /app/paquets/.sauvegarde.json' || note "état non transmis à l'API (conteneur api arrêté ?)"
echo "$ETAT"
[ $OK = 1 ]
