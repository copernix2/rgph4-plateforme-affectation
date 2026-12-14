#!/usr/bin/env bash
# Obtient ou renouvelle le certificat Let's Encrypt couvrant la plateforme et CSWeb (validation HTTP par le Nginx
# de la plateforme, dossier deploy/nginx/acme), le copie dans deploy/nginx/certs puis recharge Nginx.
# Usage : bash deploy/scripts/certificat-letsencrypt.sh DOMAINE CSWEB_DOMAINE [AUTRES_NOMS...]   (EMAIL=... facultatif)
# Les noms supplémentaires (ex. anciens noms sslip.io encore utilisés par des tablettes) sont ajoutés au même
# certificat ; --expand permet d'ajouter un nom à un certificat existant sans attendre son expiration.
set -euo pipefail
DOMAINE=${1:?DOMAINE}; CSWEB_DOMAINE=${2:?CSWEB_DOMAINE}; shift 2
NOMS=(-d "$DOMAINE" -d "$CSWEB_DOMAINE")
for n in "$@"; do NOMS+=(-d "$n"); done
DEPLOY_DIR=$(cd "$(dirname "$0")/.." && pwd)
mkdir -p "$DEPLOY_DIR/nginx/acme" "$DEPLOY_DIR/nginx/certs" /etc/letsencrypt

if [ -n "${EMAIL:-}" ]; then CONTACT=(-m "$EMAIL"); else CONTACT=(--register-unsafely-without-email); fi
docker run --rm \
  -v /etc/letsencrypt:/etc/letsencrypt \
  -v "$DEPLOY_DIR/nginx/acme:/var/www/acme" \
  certbot/certbot:v2.11.0 certonly --webroot -w /var/www/acme \
  "${NOMS[@]}" --cert-name rgph4 --expand \
  --agree-tos --non-interactive --keep-until-expiring "${CONTACT[@]}"

SRC=/etc/letsencrypt/live/rgph4
if ! cmp -s "$SRC/fullchain.pem" "$DEPLOY_DIR/nginx/certs/fullchain.pem"; then
  cp -L "$SRC/fullchain.pem" "$DEPLOY_DIR/nginx/certs/fullchain.pem"
  cp -L "$SRC/privkey.pem" "$DEPLOY_DIR/nginx/certs/privkey.pem"
  chmod 600 "$DEPLOY_DIR/nginx/certs/privkey.pem"
  docker compose -f "$DEPLOY_DIR/docker-compose.yml" -f "$DEPLOY_DIR/docker-compose.csweb.yml" \
    --project-directory "$DEPLOY_DIR" exec -T nginx nginx -s reload
  echo "Certificat installé et Nginx rechargé."
else
  echo "Certificat inchangé."
fi
