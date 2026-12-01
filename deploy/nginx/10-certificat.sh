#!/bin/sh
# Sans certificat fourni (deploy/nginx/certs/fullchain.pem et privkey.pem), un certificat auto-signé est généré
# pour les tests. En production, déposez le certificat de l'INSTAT ou celui de Let's Encrypt.
set -e
D=/etc/nginx/certs
if [ ! -s "$D/fullchain.pem" ] || [ ! -s "$D/privkey.pem" ]; then
  mkdir -p "$D"
  echo "Certificat absent : génération d'un certificat auto-signé pour ${DOMAINE:-localhost}"
  openssl req -x509 -nodes -newkey rsa:2048 -days 365 -subj "/CN=${DOMAINE:-localhost}" \
    -addext "subjectAltName=DNS:${DOMAINE:-localhost},DNS:${CSWEB_DOMAINE:-csweb.localhost},DNS:localhost" \
    -keyout "$D/privkey.pem" -out "$D/fullchain.pem" 2>/dev/null
fi
