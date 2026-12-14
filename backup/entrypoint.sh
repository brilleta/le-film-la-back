#!/bin/sh
# Planifie backup.sh avec le crond de busybox. crond ne transmet pas l'environnement du conteneur aux tâches :
# il est figé dans un fichier (export -p : valeurs entre quotes) que la tâche relit.
set -eu
export -p > /run/backup.env
chmod 600 /run/backup.env
echo "${BACKUP_CRON} . /run/backup.env && /usr/local/bin/backup.sh > /proc/1/fd/1 2>&1" > /etc/crontabs/root
echo "Sauvegardes planifiées : '${BACKUP_CRON}' (${TZ}), conservées ${BACKUP_RETENTION_DAYS} jours"
exec crond -f -l 8
