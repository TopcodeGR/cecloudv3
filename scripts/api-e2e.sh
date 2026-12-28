#!/usr/bin/env bash
# API end-to-end check against a running dev server (default http://localhost:18180).
# Walks the main workflow as administrator and as a client, checks business-rule rejections,
# and deletes everything it created. Needs: curl, node. Uses the dev bootstrap admin only.
set -euo pipefail
B="${1:-${BASE_URL:-http://localhost:18180}}"
ADMIN_USER="${ADMIN_USER:-admin}"
ADMIN_PASS="${ADMIN_PASS:-dev-Passw0rd-2026}"
W="$(mktemp -d)"; command -v cygpath >/dev/null && W="$(cygpath -m "$W")"
trap 'rm -rf "$W"' EXIT
pass=0; fail=0
ok()   { pass=$((pass+1)); echo "  ok   $1"; }
bad()  { fail=$((fail+1)); echo "  FAIL $1 (got: $2)"; }
expect() { [ "$2" = "$3" ] && ok "$1" || bad "$1" "$2"; }
json() { node -e "let s='';process.stdin.on('data',d=>s+=d).on('end',()=>{const o=JSON.parse(s);console.log(eval('o'+process.argv[1]))})" "$1"; }

session() { # name -> curl wrapper using its own cookie jar; --json-body BODY sends BODY from a UTF-8 file
  local jar="$W/$1.jar" name="$1"; shift
  local args=()
  while [ $# -gt 0 ]; do
    if [ "$1" = "--json-body" ]; then printf '%s' "$2" > "$W/body.json"; args+=(-H 'Content-Type: application/json' --data-binary "@$W/body.json"); shift 2
    else args+=("$1"); shift; fi
  done
  set -- "$name" "${args[@]}"
  curl -s -o "$W/$1.out" -w '%{http_code}' -b "$jar" -c "$jar" -H 'Accept-Language: en' \
       -H "X-XSRF-TOKEN: $(grep XSRF-TOKEN "$jar" 2>/dev/null | awk '{print $7}' | tail -1)" "${@:2}"
}
body() { cat "$W/$1.out"; }
login() { session "$1" "$B/api/auth/me" >/dev/null
  session "$1" -X POST --json-body "{\"username\":\"$2\",\"password\":\"$3\"}" "$B/api/auth/login"; }

echo "== security"
expect "anonymous API call is 401" "$(session anon "$B/api/products")" 401
session anon "$B/api/auth/me" >/dev/null
expect "POST without CSRF token is 403" "$(curl -s -o /dev/null -w '%{http_code}' -X POST -H 'Content-Type: application/json' -d '{}' "$B/api/auth/login")" 403
expect "admin login" "$(login admin "$ADMIN_USER" "$ADMIN_PASS")" 200

U="e2e-$(date +%s)"
echo "== administrator workflow ($U)"
expect "create client login" "$(session admin -X POST --json-body "{\"username\":\"$U\",\"password\":\"E2e-Passw0rd-xyz\"}" "$B/api/admin/users")" 200
UID_=$(body admin | json .id)
expect "weak password rejected (422)" "$(session admin -X PUT --json-body '{"password":"123"}' "$B/api/admin/users/$UID_/password")" 422
expect "create business profile" "$(session admin -X POST --json-body '{"businessName":"E2E Μηχανουργική ΑΕ","vatNumber":"999999999","taxOffice":"Α ΘΕΣΣΑΛΟΝΙΚΗΣ","country":"GR","city":"Θεσσαλονίκη","postalCode":"54627","street":"Εγνατίας","streetNumber":"1","phone":"2310000000","language":"el"}' "$B/api/admin/users/$UID_/manufacturer")" 200
MID=$(body admin | json .id)
expect "declaration defaults" "$(session admin -X PUT --json-body '{"signaturePlace":"Θεσσαλονίκη","fields":{"accreditedBody":"-","liftingMachineUsageLocation":"Εργοστάσιο","conformityAssessmentProcedure":"Annex VI"}}' "$B/api/admin/manufacturers/$MID/declaration-defaults")" 200
expect "create product" "$(session admin -X POST --json-body '{"name":"Ανυψωτική πλατφόρμα ΑΠ-1","legalActCode":"MR_2023_1230","standards":"EN ISO 12100:2010\nEN 280:2013+A1:2015","additionalLegislation":"2014/30/EU"}' "$B/api/admin/manufacturers/$MID/products")" 200
PID=$(body admin | json .id)
expect "duplicate product name rejected (422)" "$(session admin -X POST --json-body '{"name":"Ανυψωτική πλατφόρμα ΑΠ-1","legalActCode":"MR_2023_1230"}' "$B/api/admin/manufacturers/$MID/products")" 422
expect "reserve 3 units" "$(session admin -X POST --json-body '{"count":3}' "$B/api/admin/products/$PID/units/batch")" 200
UNIT=$(body admin | json '[0].id')
expect "batch of 0 rejected (422)" "$(session admin -X POST --json-body '{"count":0}' "$B/api/admin/products/$PID/units/batch")" 422
printf '%%PDF-1.4 e2e manual' > "$W/manual.pdf"
expect "admin uploads user manual" "$(session admin -F "file=@$W/manual.pdf;type=application/pdf" "$B/api/admin/products/$PID/documents?category=USAGE_MANUALS")" 200
DOC=$(body admin | json .id)
expect "QR code PNG" "$(session admin "$B/api/admin/units/$UNIT/qr.png")" 200

echo "== client workflow"
expect "client login (case-insensitive username)" "$(login client "${U^^}" "E2e-Passw0rd-xyz")" 200
expect "client sees own products" "$(session client "$B/api/products")" 200
expect "products list has 1 item" "$(body client | json .total)" 1
expect "client cannot use admin API (403)" "$(session client "$B/api/admin/clients")" 403
expect "edit type and serial number" "$(session client -X PUT --json-body '{"serialNumber":"AP1-0001","typeDesignation":"AP-1"}' "$B/api/units/$UNIT")" 200
expect "create declaration from defaults" "$(session client -X POST "$B/api/units/$UNIT/declaration")" 200
expect "defaults copied (signature place)" "$(body client | json .signaturePlace)" "Θεσσαλονίκη"
expect "template fields generated" "$(body client | json '.template.fields.length')" 3
expect "second declaration rejected (422)" "$(session client -X POST "$B/api/units/$UNIT/declaration")" 422
expect "complete declaration" "$(session client -X PUT --json-body '{"issueDate":"2026-12-18","productionDate":"2026-12-01","signatoryName":"Γ. Παπαδόπουλος","signaturePlace":"Θεσσαλονίκη","beneficiaryName":"","fields":{"accreditedBody":"-","liftingMachineUsageLocation":"Εργοστάσιο","conformityAssessmentProcedure":"Annex VI"}}' "$B/api/units/$UNIT/declaration")" 200
expect "declaration PDF" "$(session client "$B/api/units/$UNIT/declaration.pdf")" 200
head -c 5 "$W/client.out" | grep -q '%PDF-' && ok "PDF signature" || bad "PDF signature" "$(head -c 5 "$W/client.out")"
cp "$W/client.out" "${PDF_OUT:-/dev/null}" 2>/dev/null || true
expect "client cannot delete admin document (422)" "$(session client -X DELETE "$B/api/documents/$DOC")" 422
expect "client upload to manufacturer category" "$(session client -F "file=@$W/manual.pdf;type=application/pdf" "$B/api/products/$PID/documents?category=PHOTOS")" 200
expect "client upload to admin category rejected (422)" "$(session client -F "file=@$W/manual.pdf;type=application/pdf" "$B/api/products/$PID/documents?category=RISK_ASSESSMENT_STUDY")" 422

echo "== MD 2006/42 after its repeal"
expect "switch product to MD 2006/42" "$(session admin -X PUT --json-body '{"name":"Ανυψωτική πλατφόρμα ΑΠ-1","legalActCode":"MD_2006_42","standards":"EN ISO 12100:2010"}' "$B/api/admin/products/$PID")" 200
expect "MD declaration dated 2027-01-20 rejected (422)" "$(session client -X PUT --json-body '{"issueDate":"2027-01-20","productionDate":"2026-12-01","signatoryName":"x","signaturePlace":"y","fields":{}}' "$B/api/units/$UNIT/declaration")" 422
expect "MD declaration dated 2027-01-19 accepted" "$(session client -X PUT --json-body '{"issueDate":"2027-01-19","productionDate":"2026-12-01","signatoryName":"x","signaturePlace":"y","fields":{}}' "$B/api/units/$UNIT/declaration")" 200

echo "== public unit page (QR)"
PUB=$(session admin "$B/api/admin/manufacturers/$MID" >/dev/null; body admin | json .publicId)
expect "public page" "$(session anon "$B/api/public/units/$PUB/$PID/$UNIT")" 200
expect "public page lists the manual" "$(body anon | json '.groups[0].files.length')" 1
expect "public declaration PDF" "$(session anon "$B/api/public/units/$PUB/$PID/$UNIT/declaration.pdf")" 200
expect "wrong manufacturer id is 404" "$(session anon "$B/api/public/units/00000000-0000-0000-0000-000000000000/$PID/$UNIT")" 404

echo "== legacy public API (printed QR codes)"
L="$B/api/external/users/$PUB/machines/$PID"
expect "legacy machine public files" "$(session anon "$L")" 200
expect "legacy usageManual has the manual" "$(body anon | json .usageManual.length)" 1
FURL=$(body anon | json .usageManual[0].url)
expect "legacy file url downloads" "$(session anon "$B$FURL")" 200
expect "legacy doc exists" "$(session anon "$L/serial-numbers/$UNIT/doc")" 200
expect "legacy doc exists = true" "$(body anon)" true
expect "legacy doc pdf" "$(session anon "$L/serial-numbers/$UNIT/doc/pdf")" 200
expect "legacy wrong user id is 404" "$(session anon "$B/api/external/users/00000000-0000-0000-0000-000000000000/machines/$PID")" 404
expect "QR page route serves the SPA" "$(curl -s -o /dev/null -w '%{http_code}' "$B/public-ui/users/$PUB/machines/$PID/serial-numbers/$UNIT")" 200

echo "== lockout"
for i in 1 2 3 4 5; do login lock "$U" "wrong-password-$i" >/dev/null; done
expect "locked after 5 failures, even with the right password" "$(login lock2 "$U" "E2e-Passw0rd-xyz")" 401

echo "== cleanup"
expect "delete client with everything" "$(session admin -X DELETE "$B/api/admin/users/$UID_")" 204
expect "client session ended" "$(session client "$B/api/products")" 401
echo "passed $pass, failed $fail"
[ "$fail" -eq 0 ]
