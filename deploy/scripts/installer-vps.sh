#!/usr/bin/env bash
# Installation complète d'un serveur de test RGPH-4 sur un VPS Linux (Ubuntu/Debian) vierge :
#   Docker, CSWeb Community (+ base de breakout PostgreSQL), plateforme d'affectation, HTTPS Let's Encrypt.
#
# À lancer en root, depuis le dépôt de la plateforme déjà présent sur le serveur :
#   sudo bash deploy/scripts/installer-vps.sh [--ip 77.216.183.43] [--domaine affectation.x] [--csweb-domaine csweb.x]
#                                             [--email admin@x] [--sans-letsencrypt] [--demo]
# Sans --domaine, les noms gratuits sslip.io sont utilisés (affectation.<ip>.sslip.io, csweb.<ip>.sslip.io) :
# ils pointent déjà vers l'IP du serveur, donc Let's Encrypt peut délivrer un vrai certificat sans acheter de domaine.
#
# Le script est rejouable : les mots de passe générés au premier passage sont conservés dans /opt/rgph4/secrets.env
# et les identifiants à communiquer sont écrits dans /opt/rgph4/IDENTIFIANTS.txt (lisibles par root seulement).
set -euo pipefail

BASE=/opt/rgph4
SECRETS=$BASE/secrets.env
CSWEB_DIR=$BASE/csweb-community
CSWEB_DEPOT=https://github.com/BOUNADRAME/csweb-community.git
DEPLOY_DIR=$(cd "$(dirname "$0")/.." && pwd)
IP="" DOMAINE="" CSWEB_DOMAINE="" EMAIL="" LETSENCRYPT=1 DEMO=false

while [ $# -gt 0 ]; do
  case "$1" in
    --ip) IP=$2; shift 2 ;;
    --domaine) DOMAINE=$2; shift 2 ;;
    --csweb-domaine) CSWEB_DOMAINE=$2; shift 2 ;;
    --email) EMAIL=$2; shift 2 ;;
    --sans-letsencrypt) LETSENCRYPT=0; shift ;;
    --demo) DEMO=true; shift ;;
    *) echo "Option inconnue : $1"; exit 2 ;;
  esac
done

etape() { printf '\n\033[1;34m==> %s\033[0m\n' "$*"; }
alea() { openssl rand -base64 48 | tr -dc 'A-Za-z0-9' | head -c "${1:-24}"; }

[ "$(id -u)" -eq 0 ] || { echo "À lancer en root (sudo)."; exit 1; }
[ -f "$DEPLOY_DIR/docker-compose.yml" ] || { echo "Dossier deploy introuvable ($DEPLOY_DIR)."; exit 1; }
mkdir -p "$BASE"; chmod 700 "$BASE"

# ---------------------------------------------------------------------------------------------------------------
etape "Paquets système et Docker"
export DEBIAN_FRONTEND=noninteractive
apt-get update -qq
apt-get install -y -qq ca-certificates curl git openssl >/dev/null
if ! command -v docker >/dev/null 2>&1; then
  curl -fsSL https://get.docker.com | sh
fi
systemctl enable --now docker >/dev/null 2>&1 || true
docker compose version >/dev/null || { echo "Le plugin « docker compose » manque."; exit 1; }

# Les builds Java et Next.js demandent de la mémoire : swap de 4 Go si la machine a moins de 6 Go et pas de swap.
MEM_MO=$(awk '/MemTotal/ {print int($2/1024)}' /proc/meminfo)
if [ "$MEM_MO" -lt 6000 ] && ! swapon --show | grep -q .; then
  etape "Ajout d'un swap de 4 Go (RAM : ${MEM_MO} Mo)"
  fallocate -l 4G /swapfile && chmod 600 /swapfile && mkswap /swapfile >/dev/null && swapon /swapfile
  grep -q '^/swapfile' /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab
fi

# ---------------------------------------------------------------------------------------------------------------
etape "Noms de domaine"
[ -n "$IP" ] || IP=$(curl -fsS4 https://api.ipify.org || hostname -I | awk '{print $1}')
TIRETS=${IP//./-}
[ -n "$DOMAINE" ] || DOMAINE="affectation.$TIRETS.sslip.io"
[ -n "$CSWEB_DOMAINE" ] || CSWEB_DOMAINE="csweb.$TIRETS.sslip.io"
echo "Plateforme : https://$DOMAINE"
echo "CSWeb      : https://$CSWEB_DOMAINE"

# Secrets générés une seule fois
if [ ! -f "$SECRETS" ]; then
  cat > "$SECRETS" <<EOF
MYSQL_PASSWORD=$(alea)
MYSQL_ROOT_PASSWORD=$(alea)
PG_BREAKOUT_PASSWORD=$(alea)
CSWEB_APP_SECRET=$(alea 32)
CSWEB_JWT_SECRET=$(alea 48)
CSWEB_WEBHOOK_TOKEN=$(openssl rand -hex 32)
CSWEB_ADMIN_PASSWORD=$(alea 16)
CSWEB_SERVICE_PASSWORD=$(alea 20)
LECTURE_PASSWORD=$(alea)
POSTGRES_PASSWORD=$(alea)
REDIS_PASSWORD=$(alea)
JWT_SECRET=$(openssl rand -base64 48 | tr -d '\n')
APP_ADMIN_PASSWORD=$(alea 16)
EOF
  chmod 600 "$SECRETS"
fi
# shellcheck disable=SC1090
. "$SECRETS"

# Remplace (ou ajoute) CLE=valeur dans un fichier .env
fixer() { local f=$1 k=$2 v=$3
  if grep -q "^#\?$k=" "$f"; then
    local e; e=$(printf '%s' "$v" | sed 's/[&|\\]/\\&/g')
    sed -i "s|^#\?$k=.*|$k=$e|" "$f"
  else printf '%s=%s\n' "$k" "$v" >> "$f"; fi
}

# ---------------------------------------------------------------------------------------------------------------
etape "CSWeb Community ($CSWEB_DIR)"
if [ ! -d "$CSWEB_DIR/.git" ]; then
  git clone -q --depth 1 "$CSWEB_DEPOT" "$CSWEB_DIR"
fi
cd "$CSWEB_DIR"
[ -f .env ] || cp .env.example .env
fixer .env APP_ENV prod
fixer .env APP_DEBUG false
fixer .env APP_TIMEZONE Indian/Antananarivo
fixer .env APP_SECRET "$CSWEB_APP_SECRET"
fixer .env BREAKOUT_MODE local
fixer .env BREAKOUT_DB_TYPE postgresql
fixer .env CSWEB_PORT 8080
fixer .env MYSQL_HOST_PORT 3306
fixer .env MYSQL_DATABASE csweb_metadata
fixer .env MYSQL_USER csweb_user
fixer .env MYSQL_PASSWORD "$MYSQL_PASSWORD"
fixer .env MYSQL_ROOT_PASSWORD "$MYSQL_ROOT_PASSWORD"
fixer .env POSTGRES_HOST postgres
fixer .env POSTGRES_DATABASE csweb_analytics
fixer .env POSTGRES_USER csweb_analytics
fixer .env POSTGRES_PASSWORD "$PG_BREAKOUT_PASSWORD"
fixer .env JWT_SECRET "$CSWEB_JWT_SECRET"
fixer .env BREAKOUT_WEBHOOK_TOKEN "$CSWEB_WEBHOOK_TOKEN"
fixer .env API_URL "https://$CSWEB_DOMAINE/api/"
chmod 600 .env

# Sur un serveur exposé, aucun port CSWeb ni base n'est publié sur Internet : seulement sur 127.0.0.1
# (Docker contourne le pare-feu ufw). Le public passe par le Nginx de la plateforme, en HTTPS.
cat > docker-compose.override.yml <<'EOF'
# Généré par rgph4 deploy/scripts/installer-vps.sh : ports limités à la machine elle-même.
services:
  csweb:
    ports: !override
      - "127.0.0.1:${CSWEB_PORT:-8080}:80"
    # /api/ n'a pas de page (404) : la santé se juge sur /api/server, qui demande une authentification (401)
    healthcheck:
      test: ["CMD-SHELL", "curl -s -o /dev/null -w '%{http_code}' http://localhost/api/server | grep -qE '^(200|401)$$'"]
  mysql:
    ports: !override
      - "127.0.0.1:${MYSQL_HOST_PORT:-3306}:3306"
  postgres:
    ports: !override
      - "127.0.0.1:5432:5432"
EOF
docker compose --profile local-postgres up -d --build

echo "Attente de CSWeb…"
for _ in $(seq 1 90); do
  curl -fsS -o /dev/null http://127.0.0.1:8080/setup/ 2>/dev/null && break
  curl -fsS -o /dev/null http://127.0.0.1:8080/api/ 2>/dev/null && break
  sleep 5
done
# mysqladmin ping répond déjà pendant l'initialisation interne de MySQL (socket local seulement) :
# on attend une vraie connexion réseau depuis le conteneur CSWeb, avec le compte de CSWeb.
for _ in $(seq 1 60); do
  docker exec -e P="$MYSQL_PASSWORD" csweb-app php -r \
    'try { new PDO("mysql:host=mysql;port=3306;dbname=csweb_metadata", "csweb_user", getenv("P")); exit(0); } catch (Exception $e) { exit(1); }' \
    2>/dev/null && break
  sleep 5
done

# Assistant d'installation CSWeb (création des tables et du compte admin), une seule fois
if ! docker exec csweb-app test -s /var/www/html/config-persist/config.php \
   && ! docker exec csweb-app test -s /var/www/html/src/AppBundle/config.php; then
  etape "Configuration initiale de CSWeb"
  CODE=$(curl -sS -o /tmp/csweb-setup.html -w '%{http_code}' http://127.0.0.1:8080/setup/configure.php \
    --data-urlencode dbname=csweb_metadata --data-urlencode dbhost=mysql \
    --data-urlencode dbusername=csweb_user --data-urlencode "dbpassword=$MYSQL_PASSWORD" \
    --data-urlencode "adminpassword=$CSWEB_ADMIN_PASSWORD" --data-urlencode timezone=Indian/Antananarivo \
    --data-urlencode maxExecutionTime=300 --data-urlencode filespath=/var/www/html/files \
    --data-urlencode "apiurl=https://$CSWEB_DOMAINE/api/" --data-urlencode upgrade=0)
  if [ "$CODE" != 302 ]; then
    echo "L'assistant CSWeb a répondu $CODE ; extrait :"; sed -e 's/<[^>]*>//g' /tmp/csweb-setup.html | grep -iE 'error|fail' | head -5
    exit 1
  fi
  docker restart csweb-app >/dev/null   # persiste config.php dans le volume
  sleep 10
fi

etape "Compte de service « plateforme » et lecteur du reporting"
HASH=$(docker exec -e P="$CSWEB_SERVICE_PASSWORD" csweb-app php -r 'echo password_hash(getenv("P"), PASSWORD_DEFAULT);')
docker exec -i csweb-mysql-metadata mysql -uroot -p"$MYSQL_ROOT_PASSWORD" csweb_metadata 2>/dev/null <<SQL
INSERT INTO cspro_users (username, password, first_name, last_name, role)
  VALUES ('plateforme', '$HASH', 'Plateforme', 'RGPH4', 2)
  ON DUPLICATE KEY UPDATE password = VALUES(password), role = 2;
CREATE USER IF NOT EXISTS 'lecture_rgph4'@'%' IDENTIFIED BY '$LECTURE_PASSWORD';
ALTER USER 'lecture_rgph4'@'%' IDENTIFIED BY '$LECTURE_PASSWORD';
GRANT SELECT ON csweb_metadata.* TO 'lecture_rgph4'@'%';
FLUSH PRIVILEGES;
SQL
docker exec -i csweb-postgres-breakout psql -q -U csweb_analytics -d csweb_analytics <<SQL
DO \$\$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'lecture_rgph4') THEN
    CREATE ROLE lecture_rgph4 LOGIN PASSWORD '$LECTURE_PASSWORD';
  ELSE
    ALTER ROLE lecture_rgph4 PASSWORD '$LECTURE_PASSWORD';
  END IF;
END \$\$;
GRANT CONNECT ON DATABASE csweb_analytics TO lecture_rgph4;
GRANT USAGE ON SCHEMA public TO lecture_rgph4;
GRANT SELECT ON ALL TABLES IN SCHEMA public TO lecture_rgph4;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT ON TABLES TO lecture_rgph4;
SQL

# ---------------------------------------------------------------------------------------------------------------
etape "Plateforme d'affectation ($DEPLOY_DIR)"
cd "$DEPLOY_DIR"
[ -f .env ] || cp .env.example .env
fixer .env DOMAINE "$DOMAINE"
fixer .env CSWEB_DOMAINE "$CSWEB_DOMAINE"
fixer .env POSTGRES_PASSWORD "$POSTGRES_PASSWORD"
fixer .env REDIS_PASSWORD "$REDIS_PASSWORD"
fixer .env JWT_SECRET "$JWT_SECRET"
fixer .env APP_ADMIN_LOGIN admin
fixer .env APP_ADMIN_MOT_DE_PASSE "$APP_ADMIN_PASSWORD"
fixer .env APP_DEMO "$DEMO"
fixer .env APP_SURVEILLANCE_SAUVEGARDE_ATTENDUE true
fixer .env CSWEB_COMPTE_SERVICE plateforme
fixer .env CSWEB_MOT_DE_PASSE_SERVICE "$CSWEB_SERVICE_PASSWORD"
fixer .env CSWEB_RESEAU csweb-community_csweb-network
fixer .env CSWEB_VOLUME_FICHIERS csweb-community_csweb_files
fixer .env CSWEB_WEBHOOK_JETON "$CSWEB_WEBHOOK_TOKEN"
fixer .env REPORTING_BREAKOUT_URL "jdbc:postgresql://postgres:5432/csweb_analytics"
fixer .env REPORTING_BREAKOUT_USER lecture_rgph4
fixer .env REPORTING_BREAKOUT_PASSWORD "$LECTURE_PASSWORD"
fixer .env REPORTING_CSWEB_URL "jdbc:mysql://mysql:3306/csweb_metadata?useSSL=false&allowPublicKeyRetrieval=true"
fixer .env REPORTING_CSWEB_USER lecture_rgph4
fixer .env REPORTING_CSWEB_PASSWORD "$LECTURE_PASSWORD"
chmod 600 .env
mkdir -p nginx/certs nginx/acme

COMPOSE=(docker compose -f docker-compose.yml -f docker-compose.csweb.yml)
[ -f docker-compose.nginx-rgph.yml ] && COMPOSE+=(-f docker-compose.nginx-rgph.yml)   # site moto-taxis partagé
"${COMPOSE[@]}" up -d --build

# ---------------------------------------------------------------------------------------------------------------
if [ "$LETSENCRYPT" = 1 ]; then
  etape "Certificat Let's Encrypt"
  sleep 5
  EMAIL="$EMAIL" bash "$DEPLOY_DIR/scripts/certificat-letsencrypt.sh" "$DOMAINE" "$CSWEB_DOMAINE" \
    || echo "ATTENTION : certificat Let's Encrypt non obtenu (port 80 fermé ?) ; le certificat auto-signé reste en place."
  cat > /etc/cron.d/rgph4-certificat <<EOF
# Renouvellement du certificat Let's Encrypt de la plateforme RGPH-4 (deux fois par semaine)
17 3 * * 1,4 root EMAIL="$EMAIL" bash $DEPLOY_DIR/scripts/certificat-letsencrypt.sh $DOMAINE $CSWEB_DOMAINE >> /var/log/rgph4-certificat.log 2>&1
EOF
fi

etape "Sauvegarde quotidienne"
[ -f "$DEPLOY_DIR/sauvegarde.env" ] || { cp "$DEPLOY_DIR/sauvegarde.env.example" "$DEPLOY_DIR/sauvegarde.env"; fixer "$DEPLOY_DIR/sauvegarde.env" SAUVEGARDE_DESTINATION ""; fixer "$DEPLOY_DIR/sauvegarde.env" SAUVEGARDE_CLE "$(openssl rand -base64 36)"; chmod 600 "$DEPLOY_DIR/sauvegarde.env"; }
mkdir -p /opt/rgph4/sauvegardes
cat > /etc/cron.d/rgph4-sauvegarde <<CRON
# Sauvegarde quotidienne de la plateforme RGPH-4 et de CSWeb (deploy/sauvegarde.env : destination hors site, clé)
30 2 * * * root bash $DEPLOY_DIR/scripts/sauvegarder.sh >> /var/log/rgph4-sauvegarde.log 2>&1
CRON
echo "Cron de sauvegarde posé (02 h 30). Renseigner SAUVEGARDE_DESTINATION dans $DEPLOY_DIR/sauvegarde.env pour la copie hors site, et garder SAUVEGARDE_CLE hors du serveur."

etape "Vérifications"
echo "Attente du démarrage de l'API (migrations Flyway)…"
for _ in $(seq 1 60); do
  C=$(curl -sk -o /dev/null -w '%{http_code}' --resolve "$DOMAINE:443:127.0.0.1" "https://$DOMAINE/api/systeme/etat" || true)
  case "$C" in 2??|401|403) break ;; esac
  sleep 5
done
"${COMPOSE[@]}" ps
echo
echo "CSWeb (API vue de l'extérieur) : $(curl -sk -o /dev/null -w '%{http_code}' --resolve "$CSWEB_DOMAINE:443:127.0.0.1" "https://$CSWEB_DOMAINE/api/server") (401 attendu : authentification demandée)"
echo "Plateforme (page d'accueil)    : $(curl -sk -o /dev/null -w '%{http_code}' --resolve "$DOMAINE:443:127.0.0.1" "https://$DOMAINE/")"

cat > "$BASE/IDENTIFIANTS.txt" <<EOF
Serveur de test RGPH-4 ($IP), installé le $(date '+%F %H:%M')

Plateforme d'affectation : https://$DOMAINE
  administrateur : admin / $APP_ADMIN_PASSWORD   (à changer à la première connexion)
CSWeb : https://$CSWEB_DOMAINE
  administrateur : admin / $CSWEB_ADMIN_PASSWORD
  compte de service de la plateforme : plateforme / $CSWEB_SERVICE_PASSWORD
Application CSPro (CFG_CSWEB_URL) : https://$CSWEB_DOMAINE/api
Breakout PostgreSQL (dans Docker) : hôte postgres, base csweb_analytics, utilisateur csweb_analytics / $PG_BREAKOUT_PASSWORD

Relance : cd $DEPLOY_DIR && ${COMPOSE[*]} up -d --build
EOF
chmod 600 "$BASE/IDENTIFIANTS.txt"
etape "Terminé. Identifiants : $BASE/IDENTIFIANTS.txt"
