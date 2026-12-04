#!/usr/bin/env bash
# Crée le rôle de réplication et l'autorise dans pg_hba.conf (lancé une fois à l'initialisation de la base, rejouable).
# Variables : REPLICATION_PASSWORD (obligatoire), REPLICATION_SECONDAIRE (adresse CIDR du secondaire ; défaut : toutes).
set -euo pipefail
PGDATA="${PGDATA:-/var/lib/postgresql/data/pgdata}"
psql -v ON_ERROR_STOP=1 -U "${POSTGRES_USER:-rgph4}" -d "${POSTGRES_DB:-rgph4}" <<SQL
DO \$\$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'replicateur') THEN
    CREATE ROLE replicateur WITH REPLICATION LOGIN PASSWORD '${REPLICATION_PASSWORD}';
  ELSE
    ALTER ROLE replicateur WITH PASSWORD '${REPLICATION_PASSWORD}';
  END IF;
END \$\$;
SQL
LIGNE="host replication replicateur ${REPLICATION_SECONDAIRE:-0.0.0.0/0} scram-sha-256"
grep -qF "$LIGNE" "$PGDATA/pg_hba.conf" || echo "$LIGNE" >> "$PGDATA/pg_hba.conf"
echo "Réplication : rôle replicateur prêt, pg_hba : $LIGNE"
