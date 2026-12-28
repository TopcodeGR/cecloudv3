# CE Cloud v3

Registry of technical documentation for machinery manufacturers: EU declarations of conformity or incorporation
(PDF), the technical file of each machine, serial numbers with QR codes, and a public page per unit for the QR code.
Rebuild of CE Cloud v2. Decisions, differences from legacy and open points: [`docs/DECISIONS.md`](docs/DECISIONS.md).

- **Backend**: Spring Boot 4.2 (Java 21), PostgreSQL 18, Flyway; legal rules as versioned JSON in
  `backend/src/main/resources/rules/`
- **Frontend**: Angular 22 + Angular Material 3, Greek and English, light and dark
- **One image**: the Angular build is served by the Spring Boot jar (`docker/Dockerfile`)

## Run it locally

Needs JDK 21, Maven, Node 22.22+, Docker.

```bash
docker compose up -d db                 # PostgreSQL on 127.0.0.1:5447
scripts/dev-backend.sh start            # http://localhost:18180 (stop: scripts/dev-backend.sh stop)
cd frontend && npm ci && npm start      # http://localhost:4310, proxies /api to 18180
```

Log in as `admin` / `dev-Passw0rd-2026` (dev profile only). `dev-backend.sh` uses `v3/.env.local` (git-ignored)
for S3 if it exists, otherwise files go to `v3/data/blobs`.

## Tests

```bash
cd backend && mvn test                  # 25 integration tests, Testcontainers (needs Docker)
cd frontend && npm test                 # unit tests (vitest)
scripts/api-e2e.sh [baseUrl]            # 46 HTTP checks; creates and deletes its own client
cd frontend && node e2e/walkthrough.mjs [baseUrl]   # browser walk-through with the installed Chrome,
                                                    # screenshots (light + dark) into v3/screenshots/
```

Admin credentials for the last two: `ADMIN_USER` / `ADMIN_PASS` (default: the dev admin).

## Build and run the image

```bash
docker build -f docker/Dockerfile -t cecloud-v3 .
docker run -p 8080:8080 --env-file prod.env cecloud-v3
```

| Variable | Required | Meaning |
| --- | --- | --- |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | yes | PostgreSQL (`jdbc:postgresql://host:5432/cecloud`); Flyway creates the schema |
| `S3_ENDPOINT`, `S3_REGION`, `S3_BUCKET`, `S3_ACCESS_KEY`, `S3_SECRET_KEY` | yes | Object storage for files (`https://fra1.digitaloceanspaces.com`, `fra1`, `ce-cloud-v3`); objects are private |
| `PUBLIC_BASE_URL` | yes | The address printed in QR codes, e.g. `https://v2.cecloud.gr` (keep the legacy host so old codes work) |
| `TERMS_URL` | yes | Page whose HTML is shown as the terms of use to accept |
| `BOOTSTRAP_ADMIN_USERNAME`, `BOOTSTRAP_ADMIN_PASSWORD` | first start only | Creates an administrator if none exists. Leave unset when importing legacy data |
| `LEGACY_DB_URL`, `OLD_DB_URL` | no | Sources of "Migrate old data" in the admin app; see `docs/MIGRATION.md` |
| `STORAGE_TYPE` | no | `s3` (default) or `filesystem` (`STORAGE_FS_ROOT`, default `/data/blobs`) |
| `SECURE_COOKIES` | no | `true` (default); set `false` only for plain-http testing |
| `APP_MAX_FILE_SIZE` | no | Upload limit per file, default `1MB` (as legacy) |
| `PORT` | no | Default `8080` |

The app must run behind HTTPS (secure cookies). Health: `GET /actuator/health`.

## Deploy to production

DigitalOcean App Platform, app `cecloudv3`, database `cecloudv3` on the shared cluster. The GitHub workflow
`build-image.yml` builds the image (on a release, or by hand); `deploy/deploy.sh` deploys it; the settings are in
`deploy/app.yaml`. This folder must be the root of the GitHub repository, with the secrets `DOCKER_URL`,
`DOCKER_USER` and `DOCKER_PASSWORD`.

**Go-live** (v2 keeps running until step 5):

1. Publish a GitHub release, e.g. `v3.0.0`, and wait for the image.
2. Deploy beside v2, on the app's own address: `S3_ACCESS_KEY=... S3_SECRET_KEY=... deploy/deploy.sh v3.0.0 --without-domain`.
   Leave `BOOTSTRAP_ADMIN_*` unset: the v2 administrators come with the data.
3. Import v2 (`docs/MIGRATION.md`), first with `--dry-run`:
   `DB_URL='jdbc:postgresql://<host>:25060/cecloudv3?sslmode=require' DB_USERNAME=doadmin DB_PASSWORD=... LEGACY_DB_URL='postgresql://.../cecloudv2?sslmode=require' scripts/migrate-v2.sh`
   The database cluster has only 4 free connections: nobody should use the new app, and nothing be deployed, during
   the import. If it stops with "too many connections", nothing is half-saved: run it again.
4. Log in on the app's address and check clients, a declaration PDF and a public page.
5. Tell clients to stop working in v2, run step 3 once more for the last changes, remove `v2.cecloud.gr` from the app
   `cecloudv2`, and run `deploy/deploy.sh v3.0.0`. Printed QR codes do not open between the last two actions.
6. Check `https://v2.cecloud.gr` and a printed QR code. Way back: remove the domain from `cecloudv3` and add it to
   `cecloudv2` again.

**From step 2 on, development must not use the bucket `ce-cloud-v3`**: deleting a client or a file in development
would delete production files. Remove `S3_BUCKET` from development (files then go to `data/blobs` with
`STORAGE_TYPE=filesystem`) or give it a bucket of its own.

Later versions: publish a release, then `deploy/deploy.sh <tag>`. A deploy logs everybody out.

## Legacy data

The importer copies the legacy database and files (read only) into v3, keeping ids so printed QR codes keep
working: [`docs/MIGRATION.md`](docs/MIGRATION.md). Legacy QR addresses are still served:
`/public-ui/users/{userId}/machines/{machineId}/serial-numbers/{snId}` and `/api/external/**`.
