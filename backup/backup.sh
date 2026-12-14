#!/bin/sh
# Un dump de la base (format custom de pg_dump, compressé) envoyé vers S3, puis suppression des dumps trop vieux.
# Lancement à la main : docker compose exec backup backup.sh
set -eu -o pipefail

log() { echo "[backup] $(date '+%Y-%m-%d %H:%M:%S') $*"; }

# Ping de surveillance optionnel (healthchecks.io ou équivalent) : alerte si une nuit n'arrive pas ou échoue
ping() {
  if [ -n "${BACKUP_PING_URL:-}" ]; then
    wget -q -T 10 -O /dev/null "${BACKUP_PING_URL}$1" || log "ping de surveillance impossible"
  fi
}

if [ -z "${S3_BUCKET:-}" ] || [ -z "${RCLONE_CONFIG_S3_ACCESS_KEY_ID:-}" ]; then
  log "ERREUR : stockage S3 non configuré (S3_BUCKET, S3_ACCESS_KEY_ID…), aucune sauvegarde faite"
  ping /fail
  exit 1
fi

file="lefilmla-$(date +%Y-%m-%dT%H%M%S).dump"
target="s3:${S3_BUCKET}/${S3_PREFIX}"
trap 'rm -f "/tmp/$file"; log "ÉCHEC"; ping /fail' EXIT

log "dump de ${PGDATABASE}"
pg_dump --format=custom --compress=6 --no-owner --file="/tmp/$file"
# Le dump doit se relire : un fichier tronqué ne part pas
pg_restore --list "/tmp/$file" > /dev/null
log "dump OK ($(du -h "/tmp/$file" | cut -f1)), envoi vers ${target}/${file}"
rclone copyto "/tmp/$file" "${target}/${file}"
rclone delete --min-age "${BACKUP_RETENTION_DAYS}d" --include 'lefilmla-*.dump' "${target}"
rm -f "/tmp/$file"
trap - EXIT
log "terminé, dumps présents : $(rclone lsf --include 'lefilmla-*.dump' "${target}" | wc -l)"
ping ""
