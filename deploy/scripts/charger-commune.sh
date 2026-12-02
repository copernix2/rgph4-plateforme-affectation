#!/usr/bin/env bash
# Équivalent Linux de charger-commune.ps1 : ./charger-commune.sh <zip ou -> <dossier mbtiles ou -> [url] [login]
# Mot de passe : variable RGPH4_MDP, sinon demandé. COMMUNES_CSV=liste.csv importe d'abord la liste nationale des communes.
set -euo pipefail
ZIP=${1:-}; MBT=${2:-}; URL=${3:-https://localhost:8443}; LOGIN=${4:-national.demo}; TAMPON=${ZONE_TAMPON_M:-150}
[ -z "${RGPH4_MDP:-}" ] && read -rsp "Mot de passe de $LOGIN : " RGPH4_MDP && echo
JETON=$(curl -sk "$URL/api/auth/login" -H 'Content-Type: application/json' -d "{\"login\":\"$LOGIN\",\"motDePasse\":\"$RGPH4_MDP\"}" | python3 -c 'import json,sys; print(json.load(sys.stdin).get("jetonAcces",""))')
[ -z "$JETON" ] && { echo "Connexion refusée pour $LOGIN" >&2; exit 1; }
if [ -n "${COMMUNES_CSV:-}" ]; then
  echo "Import de la liste des communes $COMMUNES_CSV …"; curl -sk -X POST "$URL/api/referentiel/import/communes" -H "Authorization: Bearer $JETON" -F "fichier=@$COMMUNES_CSV"; echo
fi
if [ -n "$ZIP" ] && [ "$ZIP" != "-" ]; then
  echo "Import du dossier SIG $ZIP …"; curl -sk -X POST "$URL/api/referentiel/import/sig-commune" -H "Authorization: Bearer $JETON" -F "fichier=@$ZIP"; echo
fi
if [ -n "$MBT" ] && [ "$MBT" != "-" ]; then
  for f in "$MBT"/map_*.mbtiles; do
    b=$(basename "$f" .mbtiles); c=${b#map_}; code="${c:0:${#c}-3}_${c: -3}"
    printf '%s → %s : ' "$b" "$code"; curl -sk -X POST "$URL/api/paquets/pre-zd/$code" -H "Authorization: Bearer $JETON" -F "fichiers=@$f" -F "zoneTamponM=$TAMPON" | cut -c1-200; echo
  done
fi
