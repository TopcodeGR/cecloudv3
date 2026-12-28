-- Empty database that receives a pg_restore of the legacy dump (scripts/restore-legacy.sh).
-- The importer reads it; the application never writes to it.
create database cecloud_legacy owner cecloud;
