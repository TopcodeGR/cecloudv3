# From the admin app

Users → **Μεταφορά παλιών δεδομένων / Migrate old data**: choose the source, run **Check without saving**, then
**Migrate**. It runs the importers described below in the web application, so everything said about them holds
(only what is missing, sources only read). The import continues when the dialog is closed; a restart or deploy
stops it, and the next run completes it.

A source can be chosen when the server has its settings: `LEGACY_DB_URL` (v2; with `LEGACY_DB_USERNAME` and
`LEGACY_DB_PASSWORD` for a JDBC URL) or `OLD_DB_URL` (oldest version;
`OLD_DB_USERNAME` and `OLD_DB_PASSWORD` default to the application's own database login), plus the keys of the old bucket
(`LEGACY_S3_*`, by default the `S3_*` keys). In development v2 defaults to the local copy `cecloud_legacy`.
`deploy/app.yaml` sets `OLD_DB_URL` (database `cecloud` on the same cluster) and not `LEGACY_DB_URL`.

# Migrating CE Cloud v2 data and files

`scripts/migrate-v2.sh` brings over what is missing from v2 and can be run again while v2 is still in use. The
importer is `gr.cecloud.migration.LegacyImporter` (profile `migration`).

```bash
scripts/migrate-v2.sh --dry-run     # report only, saves nothing: start here
scripts/migrate-v2.sh               # import; option: --no-files
```

Set `LEGACY_DB_URL` in `.env.local` to the live v2 database (`postgresql://user:password@host:port/db?sslmode=require`);
without it the script reads the local copy made by `scripts/restore-legacy.sh`, which has only what the dump had.
The target is the dev database, or `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` when `DB_URL` is set.

- **Never twice.** Table `legacy_import` lists every v2 record already taken, including the import of 2026-12-19.
  Records deleted in v3 do not come back, and later edits in v2 (also a changed password) are not copied.
- **One exception:** a unit that still has its placeholder serial number and no declaration in v3 takes the serial
  number it was given in v2, because its declaration prints it.
- **A client already in v3** by another way (same username, similar business name) is linked, not added again.
- **Ids.** v3 hands out ids from 100000 on, so new v2 rows keep theirs. Where one was already taken, the row gets a
  new id and the printed QR code is resolved through `legacy_id`.

## What it does

1. **Database step** (one transaction). It reads the v2 database, live or a restored copy, in read-only sessions
   and writes the v3 schema. A row keeps its legacy id if it is free: manufacturer = `account`,
   product = `machine`, unit = `serial_number`, declaration = `doc`, document = `machine_file`. The
   manufacturer's `public_id` is `account.userid`, so **every QR code already printed keeps resolving**, both
   through the page `/public-ui/users/{userId}/machines/{machineId}/serial-numbers/{snId}` and through the
   legacy API `/api/external/...`. Password hashes are copied unread. Each declaration is linked to the
   template version of its legal act that was in force on its issue date.
2. **File step** (after the commit; safe to repeat, because objects already copied are skipped):
   - technical-file documents go from the legacy bucket to `manufacturers/{m}/products/{p}/legacy-{fileId}`;
   - logos and signatures go to `manufacturers/{m}/{logo|signature}-legacy`, whether they sat in the legacy
     bucket or on the public image hosts that legacy linked to (i.ibb.co, postimg, cecloud.gr);
   - WebP images are converted to PNG, because the PDF renderer only takes PNG and JPEG.

   **The legacy bucket is only read.** `LegacyBucket` exposes GET alone, and the importer refuses to start if
   the target bucket is missing or equals the legacy one. All objects are written PRIVATE.
3. **Report**: `migration-reports/migration-<time>.md` and `.json` (git-ignored) give legacy against imported
   counts per entity, file outcomes, and issues listed by legacy id only.

## Running it (dev)

```bash
docker compose up -d db
scripts/restore-legacy.sh                       # ../cecloudv2.dump -> database cecloud_legacy
set -a; . ./.env.local; set +a                  # S3 credentials (git-ignored), target bucket ce-cloud-v3 (fra1)
cd backend && STORAGE_TYPE=s3 mvn spring-boot:run -Dspring-boot.run.profiles=dev,migration
```

## Production

Run it with the production settings (`DB_*`, `S3_*` pointing at `ce-cloud-v3`) plus `LEGACY_DB_URL`,
`LEGACY_DB_USERNAME`, `LEGACY_DB_PASSWORD` and the `LEGACY_S3_*` settings (the defaults are nyc3 /
`ce-cloud-s3`; the keys default to `S3_ACCESS_KEY` / `S3_SECRET_KEY`), on an empty database and **without**
`BOOTSTRAP_ADMIN_*`, so the legacy administrator login comes across with its own password.

## Result on the full dump (2026-12-19)

| Entity | Legacy | Imported | Note |
| --- | ---: | ---: | --- |
| manufacturer (account) | 374 | 374 | 1 without a login, as in legacy |
| declaration defaults | 16 | 16 | |
| login (user) | 378 | 377 | the legacy `admin` was not imported in dev because the dev bootstrap admin has that username |
| product (machine) | 75 | 75 | |
| unit (serial number) | 1185 | 1185 | |
| declaration (doc) | 149 | 149 | all linked to template v1 of their act |
| technical document | 215 | 215 | 213 files copied; **2 files do not exist in the legacy bucket** (ids 106, 108; their legacy links return 404 too) |
| logo | 363 | 352 | 3 WebP converted to PNG; **11 dead links in legacy** (7 cecloud.gr, 2 i.ibb.co, 2 missing in the bucket) |
| signature | 27 | 27 | |

588 objects in `ce-cloud-v3` (94 MB of documents). Nothing in `ce-cloud-s3` was changed.

# Importing from the oldest CE Cloud (database `cecloud`)

`scripts/migrate-old.sh` brings over what is missing from the oldest version (Node, files in
`ce-cloud-s3` under `legacy/drive/`). It can be run again whenever that version has new data.
That application moved from MongoDB to PostgreSQL in December 2026 and kept its ids, so records imported from
MongoDB are not imported twice. MongoDB is no longer read.

```bash
scripts/migrate-old.sh --dry-run    # report only, saves nothing: start here
scripts/migrate-old.sh              # import; options: --no-files, --max-files N
```

It needs `OLD_DB_URL` (`OLD_DB_USERNAME`, `OLD_DB_PASSWORD`; the local copy is `127.0.0.1:5448/cecloud`), `S3_*` and `LEGACY_S3_*` in `.env.local`. It writes to the dev database, or to
`DB_URL` / `DB_USERNAME` / `DB_PASSWORD` when `DB_URL` is set. In production the jar can also be run directly
with `--spring.profiles.active=migration-old` and the same variables.

- **Never twice.** Table `old_import` lists every old record already handled. New units, declarations and files
  of machines imported earlier are added by the next run. Later *edits* of an imported record are not copied,
  and records deleted in v3 do not come back.
- **What was already in v3** (through v2) is recognised: accounts by username, or by business name plus VAT
  number or phone; products by name, legal act and standards; files by product, category and size. An account
  with a known username but a different business name is left out until it is confirmed with
  `OLD_ACCOUNT_LINKS=oldUserId=manufacturerId,...`.
- **Read only at the source.** The old database is only queried (its password column is never
  selected) and the old bucket is only listed and read. New logins get a random password: set one in the admin app.
- **All or nothing** for the database step; files follow one by one, and the next run completes what failed.
- The report `migration-reports/old-import-<time>.md` lists by old id everything that was left out.

Left out: machines whose user was deleted; machines whose directive has no declaration in v3; units without a
serial number or repeating one; files whose link is dead (Google Drive, cecloud.gr). No place in v3: parts list,
production sheet, messages, machine categories, e-mail. The old printed QR codes point to
`cecloud.gr/fileValidator` and keep needing the old application.
