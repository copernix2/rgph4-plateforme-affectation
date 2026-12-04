#!/usr/bin/env bash
# Point d'entrée du PostgreSQL secondaire : si le volume est vide, copie la base du principal (pg_basebackup -R : standby.signal
# et primary_conninfo posés), puis démarre PostgreSQL en secours chaud. Après une promotion (replication.sh basculer),
# standby.signal a disparu et la base démarre en principal : ce script n'y touche plus.
set -euo pipefail
PGDATA="${PGDATA:-/var/lib/postgresql/data/pgdata}"
if [ ! -s "$PGDATA/PG_VERSION" ]; then
  echo "Secondaire : copie initiale depuis ${PRIMAIRE_HOTE}:${PRIMAIRE_PORT:-5432}…"
  mkdir -p "$PGDATA"; chown postgres:postgres "$PGDATA"; chmod 700 "$PGDATA"
  export PGPASSWORD="$REPLICATION_PASSWORD"
  until pg_isready -h "$PRIMAIRE_HOTE" -p "${PRIMAIRE_PORT:-5432}" -U replicateur >/dev/null 2>&1; do echo "  principal injoignable, nouvel essai dans 10 s"; sleep 10; done
  su-exec postgres pg_basebackup -h "$PRIMAIRE_HOTE" -p "${PRIMAIRE_PORT:-5432}" -U replicateur -D "$PGDATA" -R -X stream -c fast --progress
  unset PGPASSWORD
  echo "Secondaire : copie terminée, démarrage en secours chaud."
fi
exec docker-entrypoint.sh "$@"
