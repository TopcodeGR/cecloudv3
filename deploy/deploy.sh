#!/usr/bin/env bash
# Deploys an image built by .github/workflows/build-image.yml to DigitalOcean App Platform.
# The first run creates the app "cecloudv3" (and its database); later runs update it in place.
#
#   deploy/deploy.sh v3.0.0 --without-domain   # before go-live: on the app's own ondigitalocean.app address
#   deploy/deploy.sh v3.0.0                    # go-live and later: on v2.cecloud.gr
#   deploy/deploy.sh sha-1a2b3c4               # an image from a manual workflow run
#   deploy/deploy.sh v3.0.0 --check            # only validates the spec, changes nothing
#
# Environment:
#   S3_ACCESS_KEY, S3_SECRET_KEY   the Spaces key for the bucket ce-cloud-v3. Needed the first time and to replace
#                                  the key; otherwise the (encrypted) values of the running app are kept.
#   BOOTSTRAP_ADMIN_USERNAME, BOOTSTRAP_ADMIN_PASSWORD
#                                  only for a start without v2 data: creates the first administrator. Deploy again
#                                  without them afterwards to remove them.
#
# The domain v2.cecloud.gr belongs to the app "cecloudv2" until go-live. The script stops if another app still
# holds it. The order of the go-live steps is in README.md ("Deploy to production").
#
# Needs doctl, authenticated against the account that owns the registry and the database: doctl auth init
set -euo pipefail

TAG=""
WITH_DOMAIN=1
CHECK=0
for ARG in "$@"; do
  case "$ARG" in
    --without-domain) WITH_DOMAIN=0 ;;
    --check) CHECK=1 ;;
    -*) echo "unknown option: $ARG" >&2; exit 2 ;;
    *) TAG="$ARG" ;;
  esac
done
if [[ ! "$TAG" =~ ^[A-Za-z0-9_][A-Za-z0-9_.-]*$ ]]; then
  echo "usage: $0 <image-tag> [--without-domain] [--check]   (for example v3.0.0)" >&2
  exit 2
fi

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SPEC_TEMPLATE="$HERE/app.yaml"
REPOSITORY="cecloudv3"         # DOCR repository, as pushed by build-image.yml
APP_NAME="cecloudv3"           # name: in app.yaml
DOMAIN="v2.cecloud.gr"
DB_CLUSTER="db-postgresql-fra1-02293"
DB_NAME="cecloudv3"

command -v doctl >/dev/null || { echo "doctl not found: https://docs.digitalocean.com/reference/doctl/how-to/install/" >&2; exit 1; }
doctl account get >/dev/null || { echo "doctl is not authenticated: run 'doctl auth init'" >&2; exit 1; }

# The DOCR registry name (the last part of DOCKER_URL). Defaults to the account's registry.
REGISTRY="${REGISTRY:-$(doctl registry get --format Name --no-header | tr -d '\r')}"

if [[ $CHECK == 0 ]]; then
echo "Checking that $REGISTRY/$REPOSITORY:$TAG exists..."
# Capture first, then match: doctl's errors stay visible, and the \r that doctl.exe adds
# on Windows is stripped before comparing.
# Some doctl versions ignore --format/--no-header here and print the full table, so take the
# first column and drop the header row either way.
if ! LISTING="$(doctl registry repository list-tags "$REPOSITORY" --registry "$REGISTRY" --format Tag --no-header)"; then
  echo "Could not list the tags of $REGISTRY/$REPOSITORY (see the doctl error above)." >&2
  exit 1
fi
TAGS="$(printf '%s\n' "$LISTING" | tr -d '\r' | awk 'NF && $1 != "Tag" { print $1 }')"
if ! printf '%s\n' "$TAGS" | grep -qxF -- "$TAG"; then
  echo "Image $REGISTRY/$REPOSITORY:$TAG not found. Build it first (GitHub release or the 'Build image' workflow)." >&2
  echo "Tags available: $(printf '%s' "$TAGS" | tr '\n' ' ')" >&2
  exit 1
fi
fi

# (doctl may ignore --format/--no-header, so the listings below are parsed by column, skipping header rows.)
app_id() { doctl apps list --format ID,Spec.Name --no-header | tr -d '\r' | awk -v n="$APP_NAME" '$2 == n { print $1; exit }'; }

APP_ID="$(app_id)"
LIVE_SPEC=""
if [[ -n "$APP_ID" ]]; then LIVE_SPEC="$(doctl apps spec get "$APP_ID" | tr -d '\r')"; fi
holds_domain() { grep -qE "^[[:space:]-]*domain:[[:space:]]*['\"]?${DOMAIN//./\\.}['\"]?[[:space:]]*$"; }

if [[ $WITH_DOMAIN == 0 ]]; then
  if holds_domain <<<"$LIVE_SPEC"; then
    echo "$APP_NAME already serves $DOMAIN: --without-domain would take it offline. Run again without that option." >&2
    exit 1
  fi
else
  echo "Checking that no other app holds $DOMAIN..."
  OWNER=""
  APPS="$(doctl apps list --format ID,Spec.Name --no-header | tr -d '\r')"
  while read -r ID NAME; do
    [[ -z "$ID" || "$ID" == "ID" || "$NAME" == "$APP_NAME" ]] && continue
    OTHER="$(doctl apps spec get "$ID" </dev/null | tr -d '\r')"
    if holds_domain <<<"$OTHER"; then OWNER="$NAME"; break; fi
  done <<<"$APPS"
  if [[ -n "$OWNER" ]]; then
    echo "$DOMAIN is still attached to the app \"$OWNER\". For go-live remove it there first (App Platform > $OWNER >" >&2
    echo "Settings > Domains) and run this again. To deploy beside it, add --without-domain." >&2
    [[ $CHECK == 1 ]] || exit 1
  fi
fi

echo "Checking that the database $DB_NAME exists on $DB_CLUSTER..."
CLUSTER_ID="$(doctl databases list --format ID,Name --no-header | tr -d '\r' | awk -v n="$DB_CLUSTER" '$2 == n { print $1; exit }')"
[[ -n "$CLUSTER_ID" ]] || { echo "Database cluster $DB_CLUSTER not found." >&2; exit 1; }
if ! doctl databases db list "$CLUSTER_ID" --format Name --no-header | tr -d '\r' | awk '{ print $1 }' | grep -qxF -- "$DB_NAME"; then
  if [[ $CHECK == 1 ]]; then
    echo "The database $DB_NAME does not exist yet; a deployment creates it."
  else
    echo "Creating the database $DB_NAME (Flyway creates the schema on first start)..."
    doctl databases db create "$CLUSTER_ID" "$DB_NAME" >/dev/null
  fi
fi

# The value a secret has in the running app: App Platform returns it encrypted ("EV[...]") and accepts it back.
live_secret() {
  awk -v k="$1" '$1 == "-" && $2 == "key:" { f = ($3 == k) } f && $1 == "value:" { print $2; exit }' <<<"$LIVE_SPEC" \
    | grep '^EV\[' || true
}
if [[ -n "${S3_ACCESS_KEY:-}" && -n "${S3_SECRET_KEY:-}" ]]; then
  echo "This deployment sets the Spaces key."
elif [[ -n "${S3_ACCESS_KEY:-}${S3_SECRET_KEY:-}" ]]; then
  echo "Set both S3_ACCESS_KEY and S3_SECRET_KEY, or neither." >&2; exit 2
else
  S3_ACCESS_KEY="$(live_secret S3_ACCESS_KEY)"
  S3_SECRET_KEY="$(live_secret S3_SECRET_KEY)"
  if [[ -z "$S3_ACCESS_KEY" || -z "$S3_SECRET_KEY" ]]; then
    echo "Set S3_ACCESS_KEY and S3_SECRET_KEY: the app does not have them yet." >&2; exit 2
  fi
fi
BOOTSTRAP=0
if [[ -n "${BOOTSTRAP_ADMIN_USERNAME:-}" || -n "${BOOTSTRAP_ADMIN_PASSWORD:-}" ]]; then
  [[ -n "${BOOTSTRAP_ADMIN_USERNAME:-}" && -n "${BOOTSTRAP_ADMIN_PASSWORD:-}" ]] \
    || { echo "Set both BOOTSTRAP_ADMIN_USERNAME and BOOTSTRAP_ADMIN_PASSWORD, or neither." >&2; exit 2; }
  BOOTSTRAP=1
  echo "This deployment sets the first administrator."
fi

SPEC="$(mktemp)"             # readable by the current user only
trap 'rm -f "$SPEC"' EXIT
# Values sit in single-quoted YAML, so ' is doubled; awk reads them from the environment, nothing is re-escaped.
quoted() { printf '%s' "${1//\'/\'\'}"; }
V_TAG="$TAG" V_S3_ACCESS="$(quoted "$S3_ACCESS_KEY")" V_S3_SECRET="$(quoted "$S3_SECRET_KEY")" \
V_BOOT_U="$(quoted "${BOOTSTRAP_ADMIN_USERNAME:-}")" V_BOOT_P="$(quoted "${BOOTSTRAP_ADMIN_PASSWORD:-}")" \
awk -v domain="$WITH_DOMAIN" -v bootstrap="$BOOTSTRAP" '
  function put(line, marker, value,   i) {
    i = index(line, marker)
    return i ? substr(line, 1, i - 1) value substr(line, i + length(marker)) : line
  }
  $1 == "#" && $2 == ">>>" { skip = ($3 == "domain" && !domain) || ($3 == "bootstrap" && !bootstrap); next }
  $1 == "#" && $2 == "<<<" { skip = 0; next }
  skip || $1 ~ /^#/ { next }
  {
    $0 = put($0, "__IMAGE_TAG__", ENVIRON["V_TAG"])
    $0 = put($0, "__S3_ACCESS_KEY__", ENVIRON["V_S3_ACCESS"])
    $0 = put($0, "__S3_SECRET_KEY__", ENVIRON["V_S3_SECRET"])
    $0 = put($0, "__BOOTSTRAP_ADMIN_USERNAME__", ENVIRON["V_BOOT_U"])
    $0 = put($0, "__BOOTSTRAP_ADMIN_PASSWORD__", ENVIRON["V_BOOT_P"])
    print
  }' "$SPEC_TEMPLATE" > "$SPEC"

echo "Validating the app spec..."
if [[ $CHECK == 1 ]]; then
  doctl apps spec validate --schema-only "$SPEC" >/dev/null
  echo "The spec is valid. Nothing was changed."
  exit 0
fi
doctl apps spec validate "$SPEC" >/dev/null

echo "Deploying $REPOSITORY:$TAG as $APP_NAME (creates the app if needed, then waits for the deployment)..."

if ! doctl apps create --spec "$SPEC" --upsert --wait --format ID,DefaultIngress,ActiveDeployment.ID,Created; then
  APP_ID="$(app_id)"
  if [[ -n "$APP_ID" ]]; then
    DEPLOYMENT="$(doctl apps list-deployments "$APP_ID" --format ID --no-header | tr -d '\r' | awk 'NF && $1 != "ID" { print $1; exit }')"
    echo >&2
    echo "The deployment failed. Last lines of the container log (deployment $DEPLOYMENT):" >&2
    doctl apps logs "$APP_ID" web --deployment "$DEPLOYMENT" --type run --tail 80 >&2 || true
    echo "If that is empty, try: doctl apps logs $APP_ID web --deployment $DEPLOYMENT --type deploy" >&2
  fi
  exit 1
fi

APP_ID="$(app_id)"
if [[ $WITH_DOMAIN == 1 ]]; then URL="https://$DOMAIN"; else URL="$(doctl apps get "$APP_ID" --format DefaultIngress --no-header | tr -d '\r' | grep -o 'https://.*')"; fi
echo "Done: $URL  Logs: doctl apps logs $APP_ID web --type run --follow"
