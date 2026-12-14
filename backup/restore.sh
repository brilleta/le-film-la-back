#!/bin/sh
# Restaure un dump de S3 dans la base. ÉCRASE les tables existantes.
# Usage : docker compose exec backup restore.sh            → liste les dumps disponibles
#         docker compose exec backup restore.sh latest     → restaure le plus récent
#         docker compose exec backup restore.sh <fichier>  → restaure ce dump
# Arrêter le back avant (docker compose stop back) puis le relancer : il ne doit pas écrire pendant la restauration.
set -eu -o pipefail

target="s3:${S3_BUCKET}/${S3_PREFIX}"
if [ $# -eq 0 ]; then
  rclone lsl --include 'lefilmla-*.dump' "${target}"
  exit 0
fi

file="$1"
if [ "$file" = latest ]; then
  # Noms horodatés : l'ordre alphabétique est l'ordre chronologique
  file=$(rclone lsf --include 'lefilmla-*.dump' "${target}" | sort | tail -n 1)
  [ -n "$file" ] || { echo "Aucun dump dans ${target}"; exit 1; }
fi

echo "Restauration de ${file} dans ${PGDATABASE}@${PGHOST}"
rclone copyto "${target}/${file}" "/tmp/${file}"
pg_restore --clean --if-exists --no-owner --exit-on-error --single-transaction --dbname="${PGDATABASE}" "/tmp/${file}"
rm -f "/tmp/${file}"
echo "Restauration terminée"
