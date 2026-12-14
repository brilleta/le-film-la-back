# Sauvegarde de la base : pg_dump chaque nuit vers un stockage S3 (voir le README, section Sauvegardes).
# Même version majeure que le serveur (postgres:18) : pg_dump refuse un serveur plus récent que lui.
FROM postgres:18-alpine
RUN apk add --no-cache rclone tzdata \
    && mkdir -p /root/.config/rclone && touch /root/.config/rclone/rclone.conf
# rclone est configuré par les variables RCLONE_CONFIG_S3_* (fichier vide : pas d'avertissement)
COPY entrypoint.sh backup.sh restore.sh /usr/local/bin/
RUN chmod +x /usr/local/bin/entrypoint.sh /usr/local/bin/backup.sh /usr/local/bin/restore.sh
ENTRYPOINT ["entrypoint.sh"]
