#!/usr/bin/env bash
# Remise à zéro des DONNÉES de la plateforme RGPH-4 et de CSWeb (serveur de test), en gardant les cartes MBTiles.
# Demande d'Oumar du 11/12/2026 (« partons sur du vide mais n'enlève pas les mbtiles »). Rejouable.
#
#   bash deploy/scripts/vider-donnees.sh            → affiche ce qui sera supprimé et s'arrête (répétition à blanc)
#   bash deploy/scripts/vider-donnees.sh --oui      → sauvegarde (sauvegarder.sh) puis vide
#   bash deploy/scripts/vider-donnees.sh --oui --sans-sauvegarde
#
# SUPPRIMÉ (11/12, « seuls les MBTiles sont conservés ») : équipes, vivier d'agents et comptes tablette (plateforme ET CSWeb),
#   référentiel SIG (pré-ZD, îlots, bâtis, fokontany, localités), affectations, découpages et ZD, paquets publiés,
#   manifestes, cas envoyés à CSWeb, signalements, visites, matériel, alertes, rapports, journal ; dans CSWeb : tous les cas
#   des dictionnaires (lookups compris), l'historique de synchro, les fichiers lim/ et le breakout.
# GARDÉ : comptes web (ADMIN, superviseurs, géomaticien…), régions/districts/communes (liste INSTAT réamorcée au démarrage de
#   toute façon), réglages, compte de service et administrateurs CSWeb, dictionnaires CSWeb,
#   fichiers .mbtiles (volume CSWeb files/map/ et dossier paquets de l'API : le rapprochement CSWeb les réenregistre
#   dès que les pré-ZD sont réimportées).
set -uo pipefail
DEPLOY_DIR="$(cd "$(dirname "$0")/.." && pwd)"
CSWEB_DIR="${SAUVEGARDE_CSWEB_DIR:-/opt/rgph4/csweb-community}"
OUI=0; SAUVEGARDE=1
for a in "$@"; do case "$a" in --oui) OUI=1;; --sans-sauvegarde) SAUVEGARDE=0;; *) echo "argument inconnu : $a"; exit 2;; esac; done

cd "$DEPLOY_DIR"
COMPOSE=(docker compose -f docker-compose.yml)
[ -f docker-compose.csweb.yml ] && COMPOSE+=(-f docker-compose.csweb.yml)
set -a; . ./.env; set +a
PGU="${POSTGRES_USER:-rgph4}"; PGDB="${POSTGRES_DB:-rgph4}"
psql_plateforme() { "${COMPOSE[@]}" exec -T postgis psql -v ON_ERROR_STOP=1 -U "$PGU" -d "$PGDB" "$@"; }
mysql_csweb() { (cd "$CSWEB_DIR" && unset COMPOSE_FILE COMPOSE_PROJECT_NAME && docker compose exec -T mysql sh -c 'exec mysql -uroot -p"$MYSQL_ROOT_PASSWORD" -N csweb_metadata' "$@"); }
psql_breakout() { (cd "$CSWEB_DIR" && unset COMPOSE_FILE COMPOSE_PROJECT_NAME && docker compose exec -T postgres sh -c 'exec psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d csweb_analytics' "$@"); }

TABLES_PLATEFORME="mouvements_equipement equipements visites_controle signalement_commentaires signalements alertes_envoyees rapports journal cas_csweb manifestes_equipe zd decoupages paquets_cartes localites batiments ilots fokontany affectations_commune pre_zd agents_terrain"
# Comptes tablette (chefs, agents, contrôleurs rattachés à une équipe) : supprimés de la plateforme et de CSWeb ; les profils web restent.
FILTRE_COMPTES_TABLETTE="role IN ('CHEF_EQUIPE','AGENT') OR equipe_id IS NOT NULL"

echo "== État avant =="
for t in $TABLES_PLATEFORME equipes utilisateurs communes; do
  printf '  %-26s %s\n' "$t" "$(psql_plateforme -tAc "SELECT count(*) FROM $t" 2>/dev/null || echo '?')"
done
if [ -d "$CSWEB_DIR" ]; then
  # Le CSWeb peut être partagé avec d'autres projets (ex. moto-taxis : MOTO_*) : leurs dictionnaires ne sont jamais vidés.
  EXCLURE="${VIDER_CSWEB_EXCLURE:-MOTO\\_%}"
  DICTS=$(mysql_csweb <<< "SELECT dictionary_name FROM cspro_dictionaries WHERE dictionary_name NOT LIKE '$EXCLURE'" 2>/dev/null | tr '\n' ' ')
  LISTE_DICTS=$(for d in $DICTS; do printf "'%s'," "$d"; done)
  echo "  CSWeb, dictionnaires à vider : ${DICTS:-aucun}"
  for d in $DICTS; do printf '  %-26s %s\n' "$d" "$(mysql_csweb <<< "SELECT count(*) FROM \`$d\`" 2>/dev/null || echo '?')"; done
  printf '  %-26s %s\n' "cspro_sync_history" "$(mysql_csweb <<< "SELECT count(*) FROM cspro_sync_history h JOIN cspro_dictionaries d ON d.id = h.dictionary_id WHERE d.dictionary_name IN (${LISTE_DICTS}'')" 2>/dev/null || echo '?')"
  echo "  fichiers CSWeb : $(cd "$CSWEB_DIR" && unset COMPOSE_FILE COMPOSE_PROJECT_NAME && docker compose exec -T csweb sh -c 'echo "$(ls files/map 2>/dev/null | wc -l) map, $(ls files/lim 2>/dev/null | wc -l) lim"' 2>/dev/null)"
fi
LOGINS_TABLETTE=$(psql_plateforme -tAc "SELECT login FROM utilisateurs WHERE $FILTRE_COMPTES_TABLETTE" 2>/dev/null | tr '\n' ' ')
echo "  comptes tablette à supprimer (plateforme + CSWeb) : ${LOGINS_TABLETTE:-aucun}"
echo "  cartes .mbtiles gardées côté API : $("${COMPOSE[@]}" exec -T api sh -c 'find /app/paquets -name "*.mbtiles" | wc -l' 2>/dev/null)"

if [ "$OUI" != 1 ]; then echo; echo "Répétition à blanc : rien n'a été supprimé. Relancer avec --oui pour vider."; exit 0; fi

if [ "$SAUVEGARDE" = 1 ]; then
  echo "== Sauvegarde avant suppression =="
  bash "$DEPLOY_DIR/scripts/sauvegarder.sh" || { echo "ÉCHEC de la sauvegarde : arrêt, rien n'a été supprimé."; exit 1; }
fi

echo "== Plateforme : tables vidées en une transaction =="
psql_plateforme -1 <<SQL || { echo "ÉCHEC : rien n'a été supprimé dans la base plateforme."; exit 1; }
TRUNCATE $(echo $TABLES_PLATEFORME | tr ' ' ',') RESTART IDENTITY;
DELETE FROM utilisateurs WHERE $FILTRE_COMPTES_TABLETTE;
DELETE FROM equipes;
SQL
echo "== Plateforme : fichiers des paquets (les .mbtiles restent) =="
"${COMPOSE[@]}" exec -T api sh -c 'find /app/paquets -type f ! -name "*.mbtiles" ! -name ".sauvegarde.json" -delete; find /app/paquets -mindepth 1 -type d -empty -delete' || echo "  (fichiers de l'API non nettoyés)"

if [ -d "$CSWEB_DIR" ]; then
  echo "== CSWeb : cas, historique de synchro, fichiers lim/, breakout =="
  mysql_csweb <<< "SELECT table_name FROM information_schema.tables WHERE table_schema='csweb_metadata'" 2>/dev/null | sort > /tmp/vider_tables_existantes.txt
  LISTE_LOGINS=$(for l in $LOGINS_TABLETTE; do printf "'%s'," "$l"; done)
  SQL=$({ echo "SET FOREIGN_KEY_CHECKS=0;"
          [ -n "$LISTE_LOGINS" ] && echo "DELETE FROM cspro_users WHERE username IN (${LISTE_LOGINS%,}) AND username <> 'plateforme' AND role <> 2;"  # CSWeb : rôle 1 = utilisateur, 2 = administrateur
          for d in $DICTS; do for t in "$d" "${d}_notes" "${d}_case_binary_data"; do grep -qx "$t" /tmp/vider_tables_existantes.txt && echo "TRUNCATE TABLE \`$t\`;"; done; done
          [ -n "$LISTE_DICTS" ] && echo "DELETE h FROM cspro_sync_history h JOIN cspro_dictionaries d ON d.id = h.dictionary_id WHERE d.dictionary_name IN (${LISTE_DICTS%,});"
          echo "SET FOREIGN_KEY_CHECKS=1;"; })
  printf '%s\n' "$SQL" | mysql_csweb || echo "  ÉCHEC : cas CSWeb non vidés"
  (cd "$CSWEB_DIR" && unset COMPOSE_FILE COMPOSE_PROJECT_NAME && docker compose exec -T csweb sh -c 'rm -rf files/lim/* files/ilots files/RGPH4 2>/dev/null; true')
  # un seul TRUNCATE de toutes les tables (les tables du breakout se référencent par clés étrangères, ex. affect_af_rec)
  # seulement les tables des dictionnaires vidés (préfixe = nom du dictionnaire sans _DICT, en minuscules : ud_, affect_…)
  PREFIXES=$(for d in $DICTS; do printf "'%s'," "$(echo "${d%_DICT}" | tr 'A-Z' 'a-z')"; done)
  psql_breakout <<SQL || echo "  ÉCHEC : breakout non vidé"
DO \$\$ DECLARE l text; BEGIN
  SELECT string_agg(format('public.%I', tablename), ', ') INTO l FROM pg_tables WHERE schemaname = 'public' AND tablename NOT LIKE '%cspro_meta'
    AND EXISTS (SELECT 1 FROM unnest(ARRAY[${PREFIXES}'']::text[]) p WHERE p <> '' AND tablename LIKE p || '\\_%');
  IF l IS NOT NULL THEN EXECUTE 'TRUNCATE TABLE ' || l || ' CASCADE'; END IF;
END \$\$;
SQL
fi

echo "== État après =="
for t in $TABLES_PLATEFORME equipes; do printf '  %-26s %s\n' "$t" "$(psql_plateforme -tAc "SELECT count(*) FROM $t")"; done
printf '  %-26s %s\n' "comptes tablette restants" "$(psql_plateforme -tAc "SELECT count(*) FROM utilisateurs WHERE $FILTRE_COMPTES_TABLETTE")"
[ -d "$CSWEB_DIR" ] && printf '  %-26s %s\n' "comptes CSWeb restants" "$(mysql_csweb <<< "SELECT group_concat(username) FROM cspro_users" 2>/dev/null)"
[ -d "$CSWEB_DIR" ] && for d in $DICTS; do printf '  %-26s %s\n' "$d" "$(mysql_csweb <<< "SELECT count(*) FROM \`$d\`" 2>/dev/null || echo '?')"; done
echo "Terminé : plateforme vide, cartes .mbtiles gardées. Recréer les équipes, réimporter le dossier SIG ; le rapprochement CSWeb (page Paquets) réenregistre les cartes."
