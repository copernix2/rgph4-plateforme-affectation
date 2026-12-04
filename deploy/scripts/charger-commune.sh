#!/usr/bin/env bash
# Équivalent Linux de charger-commune.ps1 : ./charger-commune.sh <zip ou -> <dossier mbtiles ou -> [url] [login]
# Mot de passe : variable RGPH4_MDP, sinon demandé. COMMUNES_CSV=liste.csv importe d'abord la liste nationale des communes.
set -uo pipefail
ZIP=${1:-}; MBT=${2:-}; URL=${3:-https://localhost:8443}; LOGIN=${4:-national.demo}; TAMPON=${ZONE_TAMPON_M:-150}
[ -z "${RGPH4_MDP:-}" ] && read -rsp "Mot de passe de $LOGIN : " RGPH4_MDP && echo
# -k : certificat auto-signé du serveur de test ; RGPH4_VERIF_TLS=1 pour exiger un certificat valide. --fail-with-body : un HTTP 4xx/5xx arrête le script.
CURL=(curl -s --fail-with-body); [ "${RGPH4_VERIF_TLS:-0}" = "1" ] || CURL+=(-k)
ECHECS=0
JETON=$("${CURL[@]}" "$URL/api/auth/login" -H 'Content-Type: application/json' -d "{\"login\":\"$LOGIN\",\"motDePasse\":\"$RGPH4_MDP\"}" | python3 -c 'import json,sys; print(json.load(sys.stdin).get("jetonAcces",""))') || true
[ -z "$JETON" ] && { echo "Connexion refusée pour $LOGIN" >&2; exit 1; }
# Affiche la réponse JSON (ou l'erreur) et compte les échecs ; pour un dépôt, signale les fichiers qui n'ont pas atteint CSWeb.
reponse() {
  local corps; corps=$(cat)
  python3 - "$corps" <<'PY' || ECHECS=$((ECHECS+1))
import json, sys
try: r = json.loads(sys.argv[1])
except Exception: print(sys.argv[1][:300]); sys.exit(1)
if isinstance(r, dict) and r.get("message"): print("REFUSÉ :", r["message"]); sys.exit(1)
if isinstance(r, list):
    for f in r:
        print(f"  {f.get('cheminCsweb')} v{f.get('version')} ({f.get('tailleOctets',0)/1e6:.1f} Mo) : {'déposé dans CSWeb' if f.get('depotCsweb')=='DEPOSE' else 'NON DÉPOSÉ (' + str(f.get('depotCsweb')) + (' : ' + f['depotErreur'] if f.get('depotErreur') else '') + ')'}")
    if any(f.get("depotCsweb") != "DEPOSE" for f in r): sys.exit(1)
else:
    print(json.dumps({k: v for k, v in r.items() if k != "avertissements"}, ensure_ascii=False))
    for a in r.get("avertissements", []): print("  AVERTISSEMENT :", a)
PY
}
if [ -n "${COMMUNES_CSV:-}" ]; then
  echo "Import de la liste des communes $COMMUNES_CSV …"; "${CURL[@]}" -X POST "$URL/api/referentiel/import/communes" -H "Authorization: Bearer $JETON" -F "fichier=@$COMMUNES_CSV" 2>&1 | reponse
fi
if [ -n "$ZIP" ] && [ "$ZIP" != "-" ]; then
  echo "Import du dossier SIG $ZIP …"; "${CURL[@]}" -X POST "$URL/api/referentiel/import/sig-commune" -H "Authorization: Bearer $JETON" -F "fichier=@$ZIP" 2>&1 | reponse
fi
if [ -n "$MBT" ] && [ "$MBT" != "-" ]; then
  for f in "$MBT"/map_*.mbtiles; do
    b=$(basename "$f" .mbtiles); c=${b#map_}; code="${c:0:${#c}-3}_${c: -3}"
    echo "$b → $code :"; "${CURL[@]}" -X POST "$URL/api/paquets/pre-zd/$code" -H "Authorization: Bearer $JETON" -F "fichiers=@$f" -F "zoneTamponM=$TAMPON" 2>&1 | reponse
  done
fi
if [ "$ECHECS" -gt 0 ]; then echo "$ECHECS opération(s) en échec ou fichier(s) non déposé(s) dans CSWeb (relance automatique toutes les minutes ; vérifier le bandeau de la plateforme)" >&2; exit 2; fi
echo "Terminé sans échec."
