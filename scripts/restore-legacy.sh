#!/usr/bin/env bash
# Restores the legacy pg_dump into the dev compose database `cecloud_legacy` (drops and recreates it).
# Uses pg_restore inside the postgres container, so no host PostgreSQL tools are needed.
# Usage: scripts/restore-legacy.sh [path-to-dump]   (default: ../cecloudv2.dump)
set -euo pipefail
cd "$(dirname "$0")/.."
DUMP="${1:-../cecloudv2.dump}"
[ -f "$DUMP" ] || { echo "dump not found: $DUMP" >&2; exit 1; }
CID=$(docker compose ps -q db)
[ -n "$CID" ] || { echo "start the database first: docker compose up -d db" >&2; exit 1; }
docker compose exec -T db psql -U cecloud -d cecloud -v ON_ERROR_STOP=1 \
  -c "drop database if exists cecloud_legacy with (force)" -c "create database cecloud_legacy owner cecloud"
docker compose exec -T db pg_restore -U cecloud -d cecloud_legacy --no-owner --no-acl < "$DUMP"
docker compose exec -T db psql -U cecloud -d cecloud_legacy -Atc \
  "select 'restored tables: ' || count(*) from information_schema.tables where table_schema='public'"
