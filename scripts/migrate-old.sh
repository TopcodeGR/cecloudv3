#!/usr/bin/env bash
# Brings into v3 whatever is missing from the oldest CE Cloud (PostgreSQL database cecloud + ce-cloud-s3/legacy/drive).
# Safe to run again at any time: only records that were not imported before are added; nothing in v3 is
# changed or deleted, and the old database and bucket are only read. See docs/MIGRATION.md.
#
# Usage: scripts/migrate-old.sh [--dry-run] [--no-files] [--max-files N]
#   --dry-run      report what would be added, save nothing (start with this)
#   --no-files     database only; files are copied by a later run
#   --max-files N  copy at most N documents; the next run continues
#
# Reads .env.local: OLD_DB_URL (with OLD_DB_USERNAME and OLD_DB_PASSWORD, or all in one as
# postgresql://user:password@host:port/cecloud?sslmode=require), S3_*, LEGACY_S3_*. Target: the dev database, or the one in DB_URL,
# DB_USERNAME and DB_PASSWORD when DB_URL is set.
set -euo pipefail
cd "$(dirname "$0")/.."
if [ -f .env.local ]; then
  # values already in the environment win over the file
  KEEP="$(export -p)"
  set -a; . ./.env.local; set +a
  eval "$KEEP"
fi
while [ $# -gt 0 ]; do
  case "$1" in
    --dry-run) export OLD_MIGRATION_DRY_RUN=true ;;
    --no-files) export OLD_MIGRATION_COPY_FILES=false ;;
    --max-files) export OLD_MIGRATION_MAX_FILES="${2:?--max-files needs a number}"; shift ;;
    *) sed -n '2,14p' "$0" >&2; exit 2 ;;
  esac
  shift
done
: "${OLD_DB_URL:?set OLD_DB_URL in .env.local}"
export STORAGE_TYPE="${STORAGE_TYPE:-s3}"
if [ -n "${DB_URL:-}" ]; then PROFILES=migration-old; else PROFILES=dev,migration-old; fi
echo "target: ${DB_URL:-dev database (127.0.0.1:5447/cecloud)}, files: $STORAGE_TYPE ${S3_BUCKET:-}"
# the production database cluster has few connections and other applications use it too
export SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE="${SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE:-2}"
cd backend
exec mvn -q spring-boot:run -Dspring-boot.run.profiles="$PROFILES"
