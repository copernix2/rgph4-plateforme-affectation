FROM nginx:1.27-alpine
RUN apk add --no-cache openssl
COPY 10-certificat.sh /docker-entrypoint.d/10-certificat.sh
COPY rgph4.conf.template /etc/nginx/templates/rgph4.conf.template
# default.conf de l'image remplacé par une configuration vide (HTTPS géré par rgph4.conf)
RUN chmod +x /docker-entrypoint.d/10-certificat.sh && : > /etc/nginx/conf.d/default.conf
