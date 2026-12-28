#!/usr/bin/env bash
# Brings into v3 whatever is missing from CE Cloud v2 (PostgreSQL + bucket ce-cloud-s3).
# Safe to run again at any time: only records that were not imported before are added, and v2 is only read.
# See docs/MIGRATION.md.
#
# Usage: scripts/migrate-v2.sh [--dry-run] [--no-files]
#   --dry-run   report what would be added, save nothing (start with this)
#   --no-files  database only; files are copied by a later run
#
# Reads .env.local: LEGACY_DB_URL (the v2 database, jdbc:postgresql://... with LEGACY_DB_USERNAME and
# LEGACY_DB_PASSWORD, or postgresql://user:password@host:port/db?sslmode=require), S3_*, LEGACY_S3_*.
# Without LEGACY_DB_URL it reads the local copy made by scripts/restore-legacy.sh.
# Target: the dev database, or the one in DB_URL, DB_USERNAME and DB_PASSWORD when DB_URL is set.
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
    --dry-run) export MIGRATION_DRY_RUN=true ;;
    --no-files) export MIGRATION_COPY_FILES=false ;;
    *) sed -n '2,14p' "$0" >&2; exit 2 ;;
  esac
  shift
done
export STORAGE_TYPE="${STORAGE_TYPE:-s3}"
if [ -n "${DB_URL:-}" ]; then PROFILES=migration; else PROFILES=dev,migration; fi
# never print credentials: only what follows the last "@" or "//", without the parameters
SOURCE="${LEGACY_DB_URL:-local copy cecloud_legacy (LEGACY_DB_URL is not set)}"
SOURCE="${SOURCE%%\?*}"; SOURCE="${SOURCE##*@}"; SOURCE="${SOURCE##*//}"
echo "source: $SOURCE"
TARGET="${DB_URL:-dev database (127.0.0.1:5447/cecloud)}"
echo "target: ${TARGET%%\?*}, files: $STORAGE_TYPE ${S3_BUCKET:-}"
# the production database cluster has few connections and other applications use it too
# (2 is the minimum: Flyway needs two)
export SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE="${SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE:-2}"
cd backend
exec mvn -q spring-boot:run -Dspring-boot.run.profiles="$PROFILES"
