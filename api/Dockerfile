# Construction (Maven) puis image d'exécution Java 21, comme Nujum (eclipse-temurin, utilisateur non root)
FROM maven:3.9-eclipse-temurin-21 AS construction
WORKDIR /src
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B -DskipTests package && cp target/*.jar /src/app.jar

FROM eclipse-temurin:21-jre-alpine
# « spring » est aussi membre du groupe 33 (www-data de CSWeb) : CSWeb remet à chaque démarrage tout son volume en
# www-data:www-data 775, ce qui retirait à la plateforme le droit d'écrire dans map/ et lim/ (« Dépôt dans CSWeb impossible »).
RUN apk add --no-cache su-exec wget && addgroup -S spring && adduser -S spring -G spring \
    && (getent group 33 >/dev/null || addgroup -S -g 33 www-data) && addgroup spring "$(getent group 33 | cut -d: -f1)" \
    && mkdir -p /app/paquets && chown -R spring:spring /app
WORKDIR /app
COPY --from=construction --chown=spring:spring /src/app.jar app.jar
# Au démarrage : rend à « spring » les volumes (paquets, fichiers CSWeb) puis lance Java sans les droits root
RUN printf '%s\n' '#!/bin/sh' 'set -e' \
    'if [ "$(id -u)" = "0" ]; then' \
    '  mkdir -p "${APP_STOCKAGE_DOSSIER:-/app/paquets}"' \
    '  chown -R spring:spring "${APP_STOCKAGE_DOSSIER:-/app/paquets}"' \
    '  # dossiers CSWeb écrits par la plateforme : racine des manifestes, map/ et lim/ (la racine du volume appartient à www-data, uid 33)' \
    '  if [ -d "${CSWEB_DOSSIER_FICHIERS:-/csweb-files}" ]; then for d in "${CSWEB_RACINE:-RGPH4}" map lim; do' \
    '    mkdir -p "${CSWEB_DOSSIER_FICHIERS:-/csweb-files}/$d"; chown 33:33 "${CSWEB_DOSSIER_FICHIERS:-/csweb-files}/$d"; chmod 2775 "${CSWEB_DOSSIER_FICHIERS:-/csweb-files}/$d"; done' \
    '    chmod -R a+rwX "${CSWEB_DOSSIER_FICHIERS:-/csweb-files}/${CSWEB_RACINE:-RGPH4}"; fi' \
    '  exec su-exec spring "$0" "$@"' \
    'fi' \
    'exec java $JAVA_OPTS -jar /app/app.jar "$@"' > /usr/local/bin/entrypoint.sh && chmod +x /usr/local/bin/entrypoint.sh
ENV JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0 -XX:+UseG1GC" \
    APP_STOCKAGE_DOSSIER=/app/paquets
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD wget -q --spider http://localhost:8080/actuator/health || exit 1
ENTRYPOINT ["/usr/local/bin/entrypoint.sh"]
