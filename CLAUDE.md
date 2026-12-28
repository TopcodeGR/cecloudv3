# CE Cloud v3 — working notes for Claude

Rebuild of CE Cloud v2 (registry of technical documentation for machinery manufacturers, EU legislation:
declarations of conformity/incorporation and the technical file). Method: `../PLAYBOOK.md`.
Decisions and the **Progress** checklist: `docs/DECISIONS.md` — read it first, tick items as they finish.
Discovery (glossary, legacy bugs): `docs/DISCOVERY.md`.

## Owner's working agreements (non-negotiable)

- Work **only inside `./v3`**. Do not change anything in the repo root: not the legacy code
  (`platform/`, `ui/`, `public-ui/`, `admin-ui/`, `landing-page/`), not the root `Dockerfile*`, `.gitignore`,
  scripts or CI/deploy files.
- `../cecloudv2.dump` holds real personal data and password hashes. Never commit it (excluded via
  `.git/info/exclude`), never read password columns, never use real credentials to log in. Reset a test
  account's password through the admin API instead.
- Object storage: write **only** to bucket `ce-cloud-v3` (DigitalOcean Spaces, fra1). The legacy bucket
  `ce-cloud-s3` (nyc3) and any other bucket may only be read (GET/HEAD/list), never written or deleted.
  Credentials live in `v3/.env.local` (git-ignored); never print them.
- Printed QR codes must keep working: keep `/public-ui/users/{userId}/machines/{machineId}/serial-numbers/{snId}`
  and the legacy API `/api/external/**` (paths and JSON shapes).
- Do not add functionality beyond the legacy app. Drop unsafe/unused things and record why.
- Commit only when the owner asks. Do not change the global toolchain. Stop only processes you started.
- Record every questionable decision in `docs/DECISIONS.md` with a date and reason.
- "UI/design" requests change the look only, not the behaviour.

## Layout

- `backend/` — Spring Boot 4 (Java 21), Maven, package by feature `gr.cecloud.<feature>`
- `frontend/` — Angular 22 standalone, signals, zoneless, Material 3; build output copied into the jar's `static/`
- `docker/Dockerfile`, `docker-compose.yml` (dev Postgres on 127.0.0.1:5447)
- `backend/src/main/resources/rules/` — versioned rule files (legal acts' declaration templates, dossier structure)

## Ports and commands

- Postgres: `docker compose up -d db` (from `v3/`) → 127.0.0.1:5447, db `cecloud`, legacy copy db `cecloud_legacy`
- Backend: `scripts/dev-backend.sh start|stop` (uses `.env.local` → S3 `ce-cloud-v3` if present, else `data/blobs`)
  or `cd backend && mvn spring-boot:run -Dspring-boot.run.profiles=dev` → http://localhost:18180
- API end-to-end check: `scripts/api-e2e.sh` (creates and deletes its own client)
- Migration: `docs/MIGRATION.md` (`scripts/restore-legacy.sh`, then profile `dev,migration`)
- Import from v2 (PostgreSQL, repeatable): `scripts/migrate-v2.sh --dry-run`, then without it
- Import from the oldest version (PostgreSQL database `cecloud`, repeatable): `scripts/migrate-old.sh --dry-run`, then without it
- Frontend: `cd frontend && npm start` → http://localhost:4310 (proxy `/api` → 18180)
- Tests: `cd backend && mvn test` (Testcontainers, needs Docker); `cd frontend && npm test`
- Browser walk-through: `cd frontend && node e2e/walkthrough.mjs [baseUrl]` (installed Chrome via playwright-core;
  screenshots light + dark into `v3/screenshots/`; fails on console errors; deletes the client it creates)
- Image: `docker build -f docker/Dockerfile -t cecloud-v3 .` (from `v3/`); env vars in `README.md`
- Logs go inside `v3/` (`*.log` is ignored) — never write anything to the repo root
- Dev admin: username `admin`, password `dev-Passw0rd-2026` (dev profile only)

## Conventions (from the playbook)

Backend: entity + top-level repository + `XxxDto` records + service + controller per feature; tenant
scoping via `CurrentUser.manufacturerId()` and `findByIdAndManufacturerId`; errors as ProblemDetail
(404 NotFound, 422 BusinessRule, 400 validation); JPA `Specification` for search; Flyway only, never edit an
applied migration; Jackson 3 wrapper types; startup loaders in `SmartInitializingSingleton`.
Frontend: `core/` (Api, models, auth, guards, interceptor, i18n, format), `shared/`, `shell/`, `pages/`;
tokens only (no hex in components); every string through i18n (el, en).

## Machine quirks

- Windows 11; Git Bash: use `MSYS_NO_PATHCONV=1` for docker paths.
- Other projects' containers use ports 5433/5435/5436, 4200, 18080.
