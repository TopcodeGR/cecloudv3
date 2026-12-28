# Phase 1 — Discovery (2026-12-19)

The legacy app (`/platform`, `/ui`, `/public-ui`, `/admin-ui`, `/landing-page`) is the source of truth for
**behaviour**. The legacy data is `./cecloudv2.dump` (pg_dump custom format, PostgreSQL 18). It was restored
into a throwaway container only to profile it with aggregate queries. Password hashes, sessions and tokens
were never selected.

## Domain glossary

| Term (EN) | Greek (UI) | Legacy name | Meaning |
| --- | --- | --- | --- |
| Manufacturer | Κατασκευαστής / Επιχείρηση | `account` (`CECloudv2Account`) | The tenant: a machinery manufacturer that is a client of the CE consultancy. Business name, VAT no. (ΑΦΜ), tax office (ΔΟΥ), address, phone, logo, signature image, preferred language. |
| User | Χρήστης | `cecloudv2_user` | A login. Exactly one per manufacturer, plus the platform administrator(s). |
| Administrator | Διαχειριστής | user with authority `ADMIN` | The CE consultancy (the person authorised to compile the technical file). Runs the dossiers on the manufacturers' behalf. |
| Product / machine | Μηχάνημα / προϊόν | `machine` | A product model placed on the market under one legal act, with the harmonised standards applied and any additional legislation. |
| Legal act | Οδηγία / Κανονισμός | `directive` | Union harmonisation legislation that determines the declaration text, e.g. Machinery Regulation (EU) 2023/1230. The "declaration of incorporation" is a separate legal-act row in the legacy data. |
| Unit | Τύπος – Αριθμός σειράς | `serial_number` | One produced unit of a product: a type designation and a serial number. The admin reserves units in batches, and each unit can get one declaration. |
| Declaration (DoC / DoI) | Δήλωση συμμόρφωσης / ενσωμάτωσης | `doc` | The EU declaration of conformity (or of incorporation) for one unit. It is rendered as a bilingual PDF from the legal act's template. |
| Declaration defaults | Στοιχεία δήλωσης συμμόρφωσης | `doc_configuration` | Per-manufacturer defaults copied into each new declaration: place of signature, notified body, place of use of the lifting machine, accessories, conformity assessment procedure. |
| Technical file document | Αρχείο τεχνικού φακέλου | `machine_file` | An uploaded document of the product's technical dossier, filed under a category. |
| Document category | Τύπος αρχείου | `machine_file_subtype` (28 codes, PRESET/MANUAL) | PRESET categories are filled by the consultancy (admin); MANUAL ones by the manufacturer. Four of them are public (shown on the QR page). |
| Public unit page | Δημόσια σελίδα (QR) | `public-ui` | The page the QR code on the machine plate opens: the DoC PDF plus the user manual, labels and two "other" file groups. |
| Terms | Όροι χρήσης | `has_accepted_terms` | A manufacturer must accept the terms before using the app. |

## Entities and real data (row counts in the dump)

| Legacy table | Rows | Notes |
| --- | --- | --- |
| `cecloudv2_user` | 378 | All passwords are 60-char BCrypt (`$2y$` 354, `$2a$` 24). 43 usernames contain upper-case letters. |
| `account` | 374 | 1 account has no user (id 9, 1 machine); 4 non-admin users have no account. `country` is free text (`GR`, `ELLADA`, `ΕΛΛΑΔΑ`, `HELLAS`, `DE`, `IND`, `GR11`). Logos are https S3 URLs. |
| `authority` / `user_authority` | 15 / 1 | Only `ADMIN` is ever assigned. The 14 fine-grained authorities are never checked (see bugs). |
| `directive` | 10 | Legal acts; each points at one Handlebars template (`file_template`, 10). |
| `machine` | 75 | Across 24 manufacturers. No duplicate names per manufacturer. |
| `serial_number` | 1185 | 1072 still have `sn = id`, 1062 `type = id` (batch defaults), 13 have `type` null. |
| `doc` | 149 | By legal act: MD 2006/42 101, GPSR 20, MR 10, LVD 7, MR-DoI 4, EMC 4, Toys 2, RED 1. Issued 2025-12-06 … 2026-12-17. |
| `doc_configuration` | 16 | |
| `machine_file` | 215 | 94 MB in S3 bucket `ce-cloud-s3` (DigitalOcean Spaces), prefix `test/`. Max size 994 282 bytes (the 1 MB multipart default). |
| `machine_file_subtype` | 28 | 14 packaging/PPWR categories have no files yet (added with the PPWR legal act). |
| `machine_category`, `machine_machine_category`, `pcd`, `materials_list`, `material`, `file_template_asset`, `refresh_sessions` | 0 | Unused. |
| `cecloudv2_session` | 18 | Legacy token store; never migrated. |

## Workflows (as the legacy app behaves)

**Administrator** (`admin-ui`, `/api/admin/**`)
1. Create a user (username and password), then its manufacturer profile (`account`), including logo and signature uploads and language.
2. Set the manufacturer's declaration defaults.
3. Create products for the manufacturer: name, legal act, standards (free text) and additional legislation (free text).
4. Reserve units in batches ("Ποσότητα προς δέσμευση"); delete a unit; download a unit's QR code (PNG) and DoC PDF.
5. Upload and delete technical-file documents in any category.
6. Reset a user's password; delete a user (deletes the account and everything under it).

**Manufacturer** (`ui`, `/api/**`)
1. Log in, accept the terms (a 412 `TERMS_NOT_ACCEPTED` blocks every call until accepted).
2. List their products and view a product read-only.
3. Technical file: see all documents, download them, upload to MANUAL categories, delete documents.
4. Units: edit type and serial number; create the declaration (defaults are copied from the declaration defaults); edit it; download its PDF.
5. The UI language comes from the account (`GR`/`EN`).

**Public** (`public-ui`, `/api/external/**`, no login)
- From the QR code (`{deployment}/public-ui/users/{userUuid}/machines/{machineId}/serial-numbers/{unitId}`): download the DoC PDF and open the public files (user manual, labels and signs, other A, other B).

**Declaration PDF**
- Handlebars template per legal act (fetched at runtime from public S3), rendered by headless Chromium (Playwright).
- Bilingual Greek/English text, fixed numbered sections, manufacturer logo and signature, the consultancy's stamp as "person authorised to compile the technical file", and a "Quality certified" footer.
- The CE mark is on every template except GPSR 2023/988 and the MR declaration of incorporation.
- The live S3 templates differ from the repo copies for GPSR and MR-DoI; the **live versions are the truth** and are the ones ported.

## Legacy bugs and oddities (fix / preserve)

| # | Finding | Decision |
| --- | --- | --- |
| B1 | Every uploaded file (the whole technical file: risk assessments, calculations) is stored with S3 `PUBLIC_READ` and a permanent unauthenticated URL. Logos and signature images too. | **Fix.** Private storage, served only through authorised endpoints. |
| B2 | Public endpoints ignore `userId` and never check that unit ⟶ product ⟶ manufacturer match; ids are sequential, so every public file and every DoC (production manager, beneficiary, place) can be enumerated. | **Fix.** Validate the full chain; the manufacturer's UUID in the URL is the secret. |
| B3 | `@RequiredAuthorities` has no aspect: it does nothing. Tenant reads (`GET /api/serial-numbers/{id}`, `PUT …/serial-numbers/{id}`, `GET …/doc/pdf`) have no ownership check, so any manufacturer can read or change another's units and declarations. `@HasAccessToResource` checks ownership **after** the method has already run (and written). | **Fix.** Every tenant query is scoped by the caller's manufacturer. |
| B4 | `/api/machines/categories` POST/DELETE are reachable by any logged-in user. | **Drop** (categories unused). |
| B5 | Access token in `localStorage`; CSRF disabled; CORS `*` with credentials. | **Fix.** Session cookie + CSRF, same origin. |
| B6 | Login lowercases the username, then matches it exactly, so the 43 users with upper-case letters in their username cannot log in. | **Fix.** Case-insensitive match; usernames stay as stored. |
| B7 | No password policy; the admin types the new password in a visible text field. No lockout. | **Fix.** Policy and lockout per the security baseline. |
| B8 | No route guards in any SPA; deletes of users, products and units have no confirmation. | **Fix.** |
| B9 | Upload validation in both UIs shows a toast but uploads anyway; 1 MB limit is client-side only (server default happens to be 1 MB). | **Fix.** Server-side limit (configurable). |
| B10 | Creating a product with an existing name returns the error "serial number already exists". | **Fix.** A proper message. |
| B11 | Deleting a user is two non-transactional calls (account, then user). | **Fix.** One transactional operation. |
| B12 | Label of `DESIGNS` is "ΣΗΜΑΝΣΗ" (signage), duplicating `LABELS_AND_SIGNS`. | **Fix.** "ΣΧΕΔΙΑ / Designs". |
| B13 | Manufacturers can delete PRESET (consultancy-provided) documents. | **Fix** (manufacturers delete only their own categories); listed as an open decision. |
| B14 | `beneficiary_name` is stored and edited but printed on no template. | **Preserve** (stored and editable, not printed). |
| B15 | DoC templates are fetched over the network from S3 at every PDF request, with Google Fonts. | **Fix.** Templates are versioned data in the app; fonts embedded. |
| B16 | `create DoC` from the tenant UI posts both dates = now and empty strings. | **Preserve** the "create with defaults, then edit" flow, but with validation on save. |
| B17 | Admin user list is not protected by `@IsAdmin` (relies only on the URL rule). | **Fix.** Role rule. |
| O1 | Usernames are handles, not e-mails; there is no self-registration and no password reset by e-mail. | **Preserve.** |
| O2 | `country` is free text with inconsistent values. | **Preserve** the values as they are (they are not printed). |
| O3 | Serial numbers default to the unit's database id; type defaults to the id too. | **Preserve** (batch reservation behaves the same). |
| O4 | The MD 2006/42 template is textually identical to the MR 2023/1230 template (including "place of use of lifting machine"). | **Preserve** in version 1; flagged for expert review. |
