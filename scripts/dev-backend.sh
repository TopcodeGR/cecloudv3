#!/usr/bin/env bash
# Starts/stops the dev backend (profile dev, port 18180) in the background; PID in .dev-backend.pid.
# With v3/.env.local present, storage is the ce-cloud-v3 bucket (S3); otherwise local files under v3/data.
set -euo pipefail
cd "$(dirname "$0")/.."
case "${1:-start}" in
  stop)
    if [ -f .dev-backend.pid ]; then
      PID=$(cat .dev-backend.pid); rm -f .dev-backend.pid
      WPID=$(netstat -ano | grep ':18180 ' | grep LISTENING | awk '{print $5}' | head -1 || true)
      [ -n "${WPID:-}" ] && taskkill //PID "$WPID" //F >/dev/null 2>&1 || kill "$PID" 2>/dev/null || true
      for i in $(seq 1 20); do netstat -ano | grep -q ":18180 .*LISTENING" || break; sleep 1; done
      echo "stopped"
    fi ;;
  start)
    if [ -f .env.local ]; then set -a; . ./.env.local; set +a; export STORAGE_TYPE=s3; fi
    V3="$(pwd)"
    (cd "$V3/backend" && nohup mvn -q spring-boot:run -Dspring-boot.run.profiles=dev "${@:2}" > "$V3/backend-run.log" 2>&1) &
    echo $! > "$V3/.dev-backend.pid"
    for i in $(seq 1 90); do grep -q 'Started CecloudApplication' backend-run.log 2>/dev/null && { echo "started on :18180"; exit 0; }; sleep 2; done
    echo "did not start; see backend-run.log" >&2; exit 1 ;;
esac
