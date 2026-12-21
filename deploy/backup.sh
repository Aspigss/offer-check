#!/bin/sh
set -eu
cd "$(dirname "$0")"
umask 077
mkdir -p backups
now=$(date -u +%Y%m%d-%H%M%S)
output=backups/offer-check-$now.sql
set -C
docker compose exec -T db sh -c 'MYSQL_PWD="$MYSQL_PASSWORD" exec mysqldump -u offer_check --single-transaction --no-tablespaces --set-gtid-purged=OFF --skip-lock-tables --no-create-db --default-character-set=utf8mb4 offer_check' > "$output.partial"
test -s "$output.partial"
if [ -e "$output" ] || [ -e "$output.gz" ]; then
    echo 'Backup name already in use.' >&2
    exit 1
fi
mv "$output.partial" "$output"
gzip "$output"
echo "Backup saved to $output.gz. It contains private data. Keep it outside the web root."
