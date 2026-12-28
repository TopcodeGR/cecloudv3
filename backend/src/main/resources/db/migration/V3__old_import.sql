-- What scripts/migrate-old.sh has already taken from the oldest CE Cloud (MongoDB). It makes the import
-- repeatable: an old record listed here is never imported again, even if it was later deleted in v3.
create table old_import (
    entity       varchar(20)  not null check (entity in ('MANUFACTURER', 'PRODUCT', 'UNIT', 'DECLARATION', 'DOCUMENT')),
    old_id       varchar(120) not null,
    target_id    bigint       not null,              -- id in v3 at import time; no foreign key on purpose
    created      boolean      not null,              -- true: the import created the row; false: it was already in v3
    imported_at  timestamptz  not null default now(),
    primary key (entity, old_id)
);
