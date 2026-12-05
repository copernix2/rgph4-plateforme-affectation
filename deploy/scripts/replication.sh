#!/usr/bin/env bash
# Réplication PostgreSQL vers un second site et bascule (sprint G15). À lancer dans deploy/ du serveur concerné.
#   bash deploy/scripts/replication.sh etat       état : rôle de la base, secondaires raccordés et retard (sur le principal),
#                                                 ou avancement de la réception (sur le secondaire)
#   bash deploy/scripts/replication.sh fichiers   copie les fichiers (volume paquets, fichiers CSWeb) vers le secondaire (rsync, à poser en cron)
#   bash deploy/scripts/replication.sh basculer   SUR LE SECONDAIRE : promeut la base en principal, démarre api/ui/nginx, rappelle la bascule DNS
#   bash deploy/scripts/replication.sh retour     SUR L'ANCIEN PRINCIPAL : l'arrête et le remet en secondaire du nouveau principal (volume réinitialisé)
set -uo pipefail
DEPLOY_DIR="$(cd "$(dirname "$0")/.." && pwd)"
cd "$DEPLOY_DIR"
set -a; . ./.env; set +a
ROLE_FICHIER="$([ -n "${PRIMAIRE_HOTE:-}" ] && echo secondaire || echo primaire)"
COMPOSE=(docker compose -f docker-compose.yml)
[ -f docker-compose.csweb.yml ] && [ -d "${SAUVEGARDE_CSWEB_DIR:-/opt/rgph4/csweb-community}" ] && COMPOSE+=(-f docker-compose.csweb.yml)
COMPOSE+=(-f "docker-compose.${ROLE_FICHIER}.yml")
DB="${POSTGRES_DB:-rgph4}"; USR="${POSTGRES_USER:-rgph4}"
sql() { "${COMPOSE[@]}" exec -T postgis psql -U "$USR" -d "$DB" -Atc "$1"; }

case "${1:-etat}" in
  etat)
    echo "Fichier de rôle : $ROLE_FICHIER (PRIMAIRE_HOTE=${PRIMAIRE_HOTE:-non défini})"
    if [ "$(sql 'select pg_is_in_recovery()')" = "t" ]; then
      echo "Base : SECONDAIRE (secours chaud, lecture seule)"
      sql "select 'reçu '||pg_last_wal_receive_lsn()||' · appliqué '||pg_last_wal_replay_lsn()||' · dernière application '||coalesce(pg_last_xact_replay_timestamp()::text,'—')||' · retard '||coalesce(extract(epoch from now()-pg_last_xact_replay_timestamp())::int::text,'?')||' s'"
      sql "select 'réception : '||coalesce(status,'arrêtée')||' depuis '||coalesce(sender_host,'?') from pg_stat_wal_receiver" || echo "réception : aucune"
    else
      echo "Base : PRINCIPALE"
      N="$(sql 'select count(*) from pg_stat_replication')"
      echo "Secondaires raccordés : $N"
      sql "select '  '||coalesce(host(client_addr),application_name)||' · '||state||' · retard '||pg_size_pretty(pg_wal_lsn_diff(pg_current_wal_lsn(), replay_lsn))||' · '||coalesce(replay_lag::text,'0') from pg_stat_replication"
    fi ;;
  fichiers)
    [ -n "${REPLICATION_FICHIERS_DESTINATION:-}" ] || { echo "REPLICATION_FICHIERS_DESTINATION (user@hote:/opt/rgph4/fichiers) manquant dans .env"; exit 1; }
    VOL="$(docker volume inspect -f '{{.Mountpoint}}' "$(docker volume ls -q | grep -m1 '_paquets$')")"
    rsync -az --delete "$VOL/" "$REPLICATION_FICHIERS_DESTINATION/paquets/" && echo "paquets copiés"
    CSW="${SAUVEGARDE_CSWEB_DIR:-/opt/rgph4/csweb-community}"
    if [ -d "$CSW" ]; then V2="$(docker volume ls -q | grep -m1 'csweb.*files')"; [ -n "$V2" ] && rsync -az --delete "$(docker volume inspect -f '{{.Mountpoint}}' "$V2")/" "$REPLICATION_FICHIERS_DESTINATION/csweb-files/" && echo "fichiers CSWeb copiés"; fi ;;
  basculer)
    [ "$ROLE_FICHIER" = secondaire ] || { echo "À lancer sur le SECONDAIRE (PRIMAIRE_HOTE défini dans .env)"; exit 1; }
    [ "$(sql 'select pg_is_in_recovery()')" = "t" ] || { echo "La base n'est pas en secours : déjà promue ?"; }
    read -r -p "Promouvoir ce serveur en PRINCIPAL ? L'ancien principal ne doit plus recevoir d'écritures (o/N) " R; [ "$R" = o ] || exit 1
    sql "select pg_promote(true, 60)" && echo "Base promue."
    [ -d "/opt/rgph4/fichiers/paquets" ] && { VOL="$(docker volume inspect -f '{{.Mountpoint}}' "$(docker volume ls -q | grep -m1 '_paquets$')")"; rsync -a /opt/rgph4/fichiers/paquets/ "$VOL/" && echo "fichiers restaurés dans le volume paquets"; }
    "${COMPOSE[@]}" up -d api ui nginx && echo "Plateforme démarrée sur ce serveur."
    echo "Reste à faire : pointer le DNS (${DOMAINE:-DOMAINE} et ${CSWEB_DOMAINE:-CSWEB_DOMAINE}) vers cette adresse, relancer certificat-letsencrypt.sh si besoin,"
    echo "retirer PRIMAIRE_HOTE du .env et relancer avec docker-compose.primaire.yml pour accueillir à son tour un secondaire." ;;
  retour)
    [ -n "${PRIMAIRE_HOTE:-}" ] || { echo "Définir PRIMAIRE_HOTE (nouveau principal) dans .env avant de remettre ce serveur en secondaire"; exit 1; }
    read -r -p "Arrêter la plateforme ici et RÉINITIALISER la base locale comme secondaire de ${PRIMAIRE_HOTE} ? (o/N) " R; [ "$R" = o ] || exit 1
    "${COMPOSE[@]}" down
    docker volume rm "$(docker volume ls -q | grep -m1 '_postgis_data$')"
    "${COMPOSE[@]}" up -d postgis && echo "Copie initiale lancée ; suivre avec : $0 etat" ;;
  *) echo "usage : $0 etat|fichiers|basculer|retour"; exit 1 ;;
esac
