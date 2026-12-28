# CE Cloud v3 — decision log

Every decision someone could question is recorded here with a date and a reason. Newest entries are
appended to the relevant section. A new session resumes from the **Progress** checklist.

## Progress

- [x] Kick-off: playbook read, dump excluded from git (`.git/info/exclude`), toolchain checked, ports chosen
- [x] Phase 1 — Discovery (`docs/DISCOVERY.md`)
- [x] Phase 2 — Scope agreement (this file, "Scope")
- [x] Phase 3 — Model: `V1__schema.sql`, reference data, rule files (legal acts, declaration templates, dossier structure) — proof: Flyway + Hibernate `validate` pass, 10 templates + 1 dossier structure loaded with hashes
- [x] Phase 4 — Backend: security baseline + tests — proof: `mvn test` 25/25 (Testcontainers PostgreSQL 18): SecurityTest, WorkflowTest, RulesTest, MigrationTest
- [x] Phase 4 — Backend: manufacturers & users (admin)
- [x] Phase 4 — Backend: products, units, QR
- [x] Phase 4 — Backend: technical file (storage)
- [x] Phase 4 — Backend: declarations + PDF rendering
- [x] Phase 4 — Backend: public unit page, terms
- [x] Phase 4 — Backend: legacy public API `/api/external/**` kept, so printed QR codes keep working (owner request) — proof: `scripts/api-e2e.sh` 46/46 against the Docker image
- [x] Phase 5 — Migration: importer + full run + reconciliation report (`docs/MIGRATION.md`)
- [x] Phase 5 — Migration: files copied from `ce-cloud-s3` (read only) into `ce-cloud-v3` (owner request) — 588 objects
- [x] Phase 5 — Migration: synthetic-fixture integration test (`MigrationTest`)
- [x] Phase 6 — Frontend: shell, tokens, i18n (el/en), login, theme
- [x] Phase 6 — Frontend: admin screens
- [x] Phase 6 — Frontend: manufacturer screens
- [x] Phase 6 — Frontend: public unit page
- [x] Phase 6 — Browser walk-through, screenshots light + dark — proof: `frontend/e2e/walkthrough.mjs` passes with 0 console errors on the dev servers and on the Docker image; 17 screenshots + the declaration PDF in `screenshots/`; `npm test` 3/3
- [x] Phase 7 — Docker image + smoke test, README, hand-over — proof: see "Verification"

## Brief (2026-12-19)

Rebuild the CE Cloud v2 app (registry of technical documentation for machinery manufacturers) from scratch in
`./v3`, following `PLAYBOOK.md`. It must follow EU legislation strictly, and stay extensible: (a) regulation
changes, (b) authoring the dossier in the app in the future (today files are made locally by an engineer and
uploaded). Legacy code is the source of truth for behaviour, used only for ideas. Port behaviour, not features.
UI in Greek and English, brand like v2.cecloud.gr. One SPA instead of three. Work only inside `./v3`.

## Kick-off

| Date | Decision | Reason |
| --- | --- | --- |
| 2026-12-19 | The dump is excluded through `.git/info/exclude` (local, untracked), not the root `.gitignore`. | The owner asked that nothing in the root directory changes; I had briefly appended to the root `.gitignore` and reverted it with `git checkout` the moment that instruction arrived. `v3/.gitignore` also ignores `*.dump`. |
| 2026-12-19 | Toolchain used as installed: JDK 21.0.9, Maven 3.9.12, Node 22.22.3, Docker 29.6, pg tools 18. No portable runtime needed. | Angular 22.3 requires Node ^22.22.3, which is satisfied. Nothing global changed. |
| 2026-12-19 | Dev ports: backend **18180**, Angular dev server **4310**, PostgreSQL **5447** (127.0.0.1 only). | 4200, 5433, 5435, 5436 and 18080 are taken by other projects. |
| 2026-12-19 | Stack: Spring Boot 4.2.1 (Java 21), Angular 22.3 + Angular Material 3, PostgreSQL 18. | Current releases; the playbook stack. PostgreSQL 18 matches the dump's server. |
| 2026-12-19 | Object storage: v3 writes **only** to the owner-provided bucket `ce-cloud-v3` (DigitalOcean Spaces, **fra1**). The legacy bucket `ce-cloud-s3` (nyc3) is only read (GET/HEAD) by the importer; nothing in it is changed. | Owner's instruction. Two separate S3 clients (target: read/write; legacy source: a read-only wrapper with GET only) make a write to the legacy bucket impossible by construction. |
| 2026-12-19 | S3 credentials were copied from `platform/src/main/resources/application-local.properties` into `v3/.env.local` (git-ignored, never printed). | Owner pointed to them. The same DO key can read nyc3 and write fra1. Rotating the key after the switch is an owner decision (it sits in plain text in the legacy repo). |

## Scope (Phase 2, 2026-12-19)

**In scope — legacy behaviour ported:**
- Administrator: users (create, reset password, delete), manufacturer profile (incl. logo and signature images,
  language, terms status), declaration defaults, products (CRUD), units (batch reserve, delete, QR PNG),
  technical file (upload/delete in every category), declaration PDF download.
- Manufacturer: terms acceptance gate, products (list/search, read-only view), technical file (view/download all,
  upload/delete in manufacturer categories), units (edit type/serial number), declaration (create from defaults,
  edit, PDF).
- Public unit page reached from the QR code: DoC PDF + public documents (user manual, labels & signs, other 1/2).
- Greek and English UI.

**Out of scope — dropped, with reasons:**

| Dropped | Why |
| --- | --- |
| Production control document (PCD), materials list | 0 rows; no UI uses them; the PDF endpoint returned an empty body. |
| Machine categories | 0 rows; create/delete endpoints were unprotected (B4). |
| Fine-grained authorities (`GET_MACHINES`, …) and the "authorities" admin screen | Never enforced (no aspect) and the screen is commented out. Two roles replace them. |
| JWT access/refresh tokens, `cecloudv2_session`, `refresh_sessions` | Replaced by the session + CSRF baseline (B5). |
| Separate admin login endpoint and the static landing page | One SPA, one login; the role decides the area. The landing page only had two login buttons. |
| `POST /api/terms/reject` | No UI calls it. |
| Swagger UI / OpenAPI endpoints in production | Not used by users; smaller attack surface. |
| Public S3 URLs for documents (`PUBLIC_READ`) | Exposed the confidential technical file (B1). |

## Architecture

| Date | Decision | Reason |
| --- | --- | --- |
| 2026-12-19 | One Spring Boot app serving the Angular build; package by feature under `gr.cecloud`. | Playbook architecture: one origin, no CORS, one image. |
| 2026-12-19 | The three legacy SPAs (`ui`, `admin-ui`, `public-ui`) and the landing page become **one** Angular app with role route groups (`/admin/**`, `/app/**`) and a public route outside the shell. | Owner allowed it; one login, one design system. |
| 2026-12-19 | The legacy public URL `/public-ui/users/{uuid}/machines/{id}/serial-numbers/{id}` is kept as an SPA route and new QR codes use the same shape. | QR codes are already printed on machine plates; they must keep working. |

## Model

| Date | Decision | Reason |
| --- | --- | --- |
| 2026-12-19 | Legal rules are versioned data, not code: `rules/declarations/<ACT>.v<N>.json` (declaration text and fields per legal act) and `rules/dossier/TECHNICAL_FILE.v1.json` (28 technical-file categories). Each file is loaded at startup with a SHA-256 content hash; the declaration stores the template version it was made with. | A regulation change becomes a new file version with `validFrom`/`validTo`; declarations already issued keep the text they were issued with. Room for in-app authoring later: the dossier structure is data too. |
| 2026-12-19 | The template used is the one in force on the **issue date** (`validTo` inclusive). MD 2006/42/EC is valid until 2027-01-19; MR 2023/1230 from 2027-01-20. | A declaration must cite the legislation in force when it is signed. |
| 2026-12-19 | The UI generates the declaration form and the declaration-defaults form from the template fields; no legal act is written into the frontend. | One place to change when the law changes. |

## Security

| Date | Decision | Reason |
| --- | --- | --- |
| 2026-12-19 | Deviation from the playbook: the `ADMIN` role **can** read and change manufacturer data. | In this business the administrator is the CE consultancy that compiles the technical file and runs the dossiers for its clients; the legacy admin app does exactly that. Admin access is still separated by role and every admin endpoint is under `/api/admin/**`. |
| 2026-12-19 | The legacy public API is kept: `GET /api/external/users/{userId}/machines/{machineId}`, `.../serial-numbers/{snId}/doc` and `.../doc/pdf`, with the same paths and JSON shapes (`MachinePublicFiles`: usageManual, labelsAndSigns, otherA and otherB, each a list of {fileName, url, subType}). The PDF is served inline, as before. The QR page address `/public-ui/users/{userId}/machines/{machineId}/serial-numbers/{snId}` is unchanged and is served by the v3 SPA. | Owner: printed QR codes on machines already in service must keep working. The migration keeps the legacy ids and `account.userid`, so every old URL resolves to the same unit. |
| 2026-12-19 | Behaviour that differs on these legacy endpoints: the userId → machine → serial-number chain is checked (404 otherwise), and file `url`s point into the app (`/api/external/.../files/{id}`) instead of to public S3 objects. | Legacy ignored userId and machineId, so sequential ids let anyone list every declaration (B2), and every file was PUBLIC_READ (B1). A real QR code always carries the correct chain, so nothing that worked before stops working. |
| 2026-12-19 | Login rotates the CSRF token and sends the new XSRF-TOKEN cookie with the login response. | Without it the SPA would send a stale token on its first write after login and get a 403. Found by `scripts/api-e2e.sh`. |
| 2026-12-19 | Spring Boot's in-memory user store is excluded. | Logins exist only in `app_user`; otherwise Boot creates a default user and logs a generated password. |
| 2026-12-19 | The XSRF-TOKEN cookie follows the session cookie: `Secure` (via `SECURE_COOKIES`, default true) and `SameSite=Lax`. It stays readable by script, as the CSRF pattern for SPAs requires. | Found in the image smoke test: the cookie had neither flag. |
| 2026-12-19 | The SPA asks `/api/auth/me` for a fresh CSRF cookie right before every login. | Logout deletes the cookie, so a second login in the same tab got 403. Found by the browser walk-through. |
| 2026-12-19 | Unknown non-SPA server paths answer 404 problem+json; known SPA routes (`/`, `/login`, `/terms`, `/admin/**`, `/app/**`, `/public-ui/**`) serve `index.html`; the legacy `/ui/**` and `/admin-ui/**` redirect to `/`. | An allow-list of SPA routes keeps `/api` and `/actuator` from ever falling back to HTML. |

## Migration

How to run it and the full results: `docs/MIGRATION.md`.

| Date | Decision | Reason |
| --- | --- | --- |
| 2026-12-19 | The importer reads a **restored copy** of the dump (database `cecloud_legacy`) over JDBC, not the dump file. | pg_restore is the only exact reader of the custom format; the importer stays plain SQL. |
| 2026-12-19 | Legacy ids are kept for manufacturers, products, units, declarations and documents; `manufacturer.public_id` = `account.userid`. | Printed QR codes contain userid, machine id and serial-number id. |
| 2026-12-19 | Password hashes are copied as they are (`$2a$`/`$2y$` BCrypt, which Spring's encoder accepts); the importer never logs or inspects them. | Clients keep their passwords. Owner rule: never read them. |
| 2026-12-19 | A legacy login whose username already exists in v3 is skipped and reported, never merged. | In dev the bootstrap `admin` exists, so the real admin hash is never usable locally. In production run on an empty database without BOOTSTRAP_ADMIN_*. |
| 2026-12-19 | Logos and signatures that legacy linked from public image hosts (i.ibb.co, postimg, cecloud.gr) are downloaded once and stored privately; dead links are reported and left empty. | The PDFs looked like this in legacy; v3 does not render arbitrary third-party URLs (CSP, availability). |
| 2026-12-19 | WebP logos (3) are converted to PNG at import (TwelveMonkeys imageio-webp). | Legacy rendered with Chromium, which shows WebP; openhtmltopdf does not. |
| 2026-12-19 | Documents whose object is missing from the legacy bucket (2) are imported as rows (name, category) without content; download answers 404. | They are listed in legacy too; deleting the rows would hide that something is missing. |
| 2026-12-19 | Migrated documents get `uploaded_by`/`uploaded_at` = null. | Legacy did not record either. |

## Frontend

| Date | Decision | Reason |
| --- | --- | --- |
| 2026-12-19 | Angular Material 3 theme (azure primary, yellow tertiary) with app tokens through `light-dark()` in `styles.scss`; the brand gradient uses the v2 navy/blue (#132845 → #08486e). Light, dark and system themes. | Brand like v2.cecloud.gr; dark mode comes from the tokens, components use no hex colours. |
| 2026-12-19 | One token is always white (`--app-paper`): previews of logos and signatures. | They are printed on white paper in the declaration; a dark preview would hide transparent or dark images. |
| 2026-12-22 | The owner's logo (`logo.png`, "CE platform by Topcode") replaces the icon and name in the sidebar, login and QR page, always on the navy gradient; its emblem is the favicon. | Its lettering is white and unreadable on a light surface. |
| 2026-12-19 | The language defaults to the manufacturer's language (legacy setting), then Greek; a choice in the menu is remembered in the browser. | Legacy stored a language per manufacturer; the menu lets the administrator and visitors of the QR page switch too (el/en were both required). |
| 2026-12-19 | Lists (clients, products) are paged and searched on the server (20/50/100 per page). | 374 clients and 1185 units after migration; paging on the server keeps the screens fast. |
| 2026-12-28 | Technical file: a category is listed when it has a file or the user may upload to it. Clients no longer see the consultancy's empty categories; administrators, who may upload everywhere, see the whole list. | Owner request. |
| 2026-12-19 | The public QR page is a mobile-first page without the app shell, with language and theme switches. | It is opened from a phone next to the machine. |

## Deliberate differences from the legacy app

See `DISCOVERY.md` → "Legacy bugs and oddities" (B1–B17) for fixes; further entries are added here as they arise.

| Date | Difference | Reason |
| --- | --- | --- |
| 2026-12-19 | Declaration PDF footer: the quality strip is drawn 96px high instead of 112px. | At 112px the strip and the CE mark are wider than A4 together, so the CE mark was cut off. |
| 2026-12-19 | Declaration PDF: the signature block (stamp, signatory, place and date) is never split across pages. | A split signature block is easy to misread as unsigned. |
| 2026-12-22 | Declaration PDF: fitted on one page. When the legacy spacing overflows, spacing and empty box space are reduced in steps, then the text (12px → 10px at the smallest); longer text continues on a second page. Value boxes grow with their text instead of having a fixed height. | Owner request: the signature was pushed to a second page (machinery, RED, toys). Text longer than a fixed-height box was printed over the next section. |

## Deployment

| Date | Decision | Reason |
| --- | --- | --- |
| 2026-12-22 | `.github/workflows/build-image.yml`, `deploy/app.yaml` and `deploy/deploy.sh` (from topenergyv2) adapted: new app and database `cecloudv3` beside `cecloudv2`, taking over `v2.cecloud.gr` at go-live. | Owner request. The QR codes contain that host; a separate app allows import and checks before the switch. |
| 2026-12-22 | No secret in `app.yaml`: they come from the environment of `deploy.sh`, and later deploys keep the encrypted values of the running app. | The copied file had an administrator password in it. |
| 2026-12-22 | 2 database connections for the app until v2 is retired; the v2 import uses 2 plus 1 for reading v2, so the new app must be idle meanwhile (it then holds 1). | The shared cluster allows 22. |

## Repeatable import from v2

| Date | Decision | Reason |
| --- | --- | --- |
| 2026-12-22 | The one-off v2 importer became repeatable (`scripts/migrate-v2.sh`); table `legacy_import` (Flyway V4) is its memory, filled with the import of 2026-12-19. | Owner request: only new v2 data, on every run. |
| 2026-12-22 | v3's own ids start at 100000 (manufacturers, products, units, declarations, documents). Units reserved in v3 therefore get placeholder serial numbers from 100000. | v2 and v3 both hand out ids while v2 is in use; QR codes printed by v2 contain v2 ids. |
| 2026-12-22 | The public QR page and `/api/external/**` fall back to `legacy_id` and the v2 user id when no row has the printed id. | A few v2 ids were already taken in v3. |
| 2026-12-22 | A v3 unit with a placeholder serial number and no declaration takes its v2 serial number. Nothing else in v3 is changed. | Clients complete reserved units later; the declaration must print the real serial number. |

## Import from the oldest CE Cloud (MongoDB)

| Date | Decision | Reason |
| --- | --- | --- |
| 2026-12-22 | `scripts/migrate-old.sh` (profile `migration-old`, `OldImporter`) with table `old_import` (Flyway V3) as its memory. | Owner request: import only what is missing, repeatable. |
| 2026-12-22 | An empty directive becomes MD 2006/42/EC; otherwise the first act named that v3 has, the rest as additional legislation. Machines naming no such act are left out and reported. | The old declaration printed 2006/42/EC for an empty field. Guessing a legal act is not acceptable. |
| 2026-12-22 | Old declarations issued before 2025 use version 1 of their act's template. v3 prints them in its own layout and text, not the old one, and refuses to save an edit with such a date. | Templates start on 2025-01-01 in v3; the acts were in force. |
| 2026-12-22 | A declaration is imported when it was signed or printed (`productionManager` or `fileCode`). | The old application created an empty one with every unit. |
| 2026-12-22 | Old units join an existing product only if legal act and standards are equal; otherwise a second product "name (2)" is added. | A declaration prints the product's standards. |
| 2026-12-22 | Old passwords are not read; new logins get a random one. | They are stored as plain text. |

## Import from the admin app

| Date | Decision | Reason |
| --- | --- | --- |
| 2026-12-28 | Button "Μεταφορά παλιών δεδομένων" on the admin's user list: choose v2 or the oldest version, check without saving, import. `POST/GET /api/admin/migration` run the same importers as the scripts, in the background, one at a time. | Owner request. New compared with legacy, which had no import. |
| 2026-12-28 | Connection details stay in the server's environment; the dialog never asks for or shows them. A source that is not set up cannot be chosen. | They are secrets, and a free address would let the server be pointed at any host. |
| 2026-12-28 | `MigrationRunner` and `OldMigrationRunner` start by profile, no longer because a source address is set. | The web application now has the address too, and the runners end the process. |
| 2026-12-28 | The last result is kept in memory. The notes in the dialog are the English lines of the report; the text of an exception is only in the log and report. | One instance only; the reports are written for the administrator, exceptions can contain addresses. |

## The oldest CE Cloud is now on PostgreSQL

| Date | Decision | Reason |
| --- | --- | --- |
| 2026-12-28 | `OldImporter` reads the PostgreSQL database `cecloud` (`OLD_DB_URL`); the MongoDB source and driver are removed, only the `bson` library stays for its `Document` type. Import rules and table `old_import` are unchanged. | Owner: the old application moved there. It kept the MongoDB ids and file links, so earlier imports are recognised. |
| 2026-12-28 | One read-only connection, one snapshot, closed before anything is written; `password_hash` is not selected and new logins still get a random password. | The shared cluster has few free connections. Owner rule on passwords. |
| 2026-12-28 | `deploy/app.yaml` sets `OLD_DB_URL` to the database `cecloud` on the cluster of v3, with the login of v3. | Same server; no new secret. |

## Verification

Final run on 2026-12-19:

| Check | Result |
| --- | --- |
| `cd backend && mvn test` (Testcontainers PostgreSQL 18) | 25/25 pass: SecurityTest 10, WorkflowTest 7, MigrationTest 6, RulesTest 2 |
| `cd frontend && npm test` | 3/3 pass |
| `cd frontend && npx ng build` (strict templates) | no errors, no warnings; initial bundle 729 kB raw / 160 kB transferred |
| `scripts/api-e2e.sh http://localhost:18190` against the Docker image | 46/46 pass (auth, CSRF, lockout, roles, tenant isolation, workflow, PDF, QR, legacy `/api/external`, SPA route) |
| `frontend/e2e/walkthrough.mjs` on the dev servers and on the Docker image | pass, 0 console errors (also no CSP violations): admin creates a client, defaults, a machine, 3 units, uploads a manual; client edits a unit, creates and completes the declaration, downloads the PDF; public QR page; cleanup |
| Image smoke test (`docker/Dockerfile`, empty database, production defaults) | Flyway from empty, 10 templates loaded; SPA deep links 200; `/api/**` 401 anonymous; health UP; `/actuator/env` refused; CSP, X-Frame-Options DENY, nosniff, Referrer-Policy present; cookies Secure |
| Migration on the full dump | all rows imported (counts in `docs/MIGRATION.md`), 588 objects in `ce-cloud-v3`, nothing written to `ce-cloud-s3` |
| Migrated data through the legacy QR endpoints | file list, download, declaration check and PDF answer as in legacy; a wrong chain answers 404 |

## Open decisions for the owner

1. **Terms of use text**: set `TERMS_URL` (the page whose HTML is shown for acceptance). Without it, migrated users who have not accepted yet cannot accept (the button stays disabled) and so cannot use the app.
2. **Rotate the DigitalOcean Spaces key**: it is in plain text in the legacy repo (`platform/.../application-local.properties`) and now also in `v3/.env.local`.
3. **Production migration**: run on an empty database **without** `BOOTSTRAP_ADMIN_*`, so the real legacy `admin` login is imported (in dev it was skipped). Then switch DNS so the QR address `/public-ui/...` is served by v3; set `PUBLIC_BASE_URL` to the same host the codes point to.
4. **11 logos are lost** (dead external links or missing objects, legacy ids in `docs/MIGRATION.md`) and **2 documents** have no file in the legacy bucket (ids 106, 108): re-upload, or accept.
5. **Legal review** of the rule files before relying on them: typos in the legacy legal texts were kept as in legacy; the PPWR declaration; the MR 2023/1230 texts that apply from 2027-01-20.
6. **Declarations are not locked after issue** (as in legacy). Locking or versioning issued declarations would be new functionality.
7. **Upload limit stays 1 MB** per file (legacy). Manuals and drawings are often larger; `APP_MAX_FILE_SIZE` changes it.
8. **B13**: a manufacturer may delete only files in the manufacturer categories (legacy let them delete any) — confirm.
9. **After the switch**: retire the legacy app and buckets, and delete `cecloudv2.dump` from the working copy.
10. **Commit and deploy**: nothing is committed (owner's rule); CI/deploy workflows were not touched, so the image build in `docker/Dockerfile` must be wired into them.
