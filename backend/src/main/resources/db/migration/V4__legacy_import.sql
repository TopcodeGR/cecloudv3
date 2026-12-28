-- What the CE Cloud v2 import has already taken (scripts/migrate-v2.sh). It makes the import repeatable: a v2
-- record listed here is never imported again, even if it was later deleted in v3.
create table legacy_import (
    entity       varchar(20)  not null check (entity in ('ACCOUNT', 'DEFAULTS', 'USER', 'MACHINE', 'UNIT', 'DOC',
                                                         'FILE', 'LOGO', 'SIGNATURE')),
    legacy_id    varchar(40)  not null,
    imported_at  timestamptz  not null default now(),
    primary key (entity, legacy_id)
);

-- the import of 2026-12-19
insert into legacy_import (entity, legacy_id)
select 'ACCOUNT', legacy_id::text from manufacturer where legacy_id is not null
union all select 'DEFAULTS', m.legacy_id::text from declaration_defaults d join manufacturer m on m.id = d.manufacturer_id
          where m.legacy_id is not null
union all select 'USER', legacy_id::text from app_user where legacy_id is not null
union all select 'MACHINE', legacy_id::text from product where legacy_id is not null
union all select 'UNIT', legacy_id::text from product_unit where legacy_id is not null
union all select 'DOC', legacy_id::text from declaration where legacy_id is not null
union all select 'FILE', legacy_id::text from technical_document where legacy_id is not null
union all select 'LOGO', legacy_id::text from manufacturer where legacy_id is not null and logo_key is not null
union all select 'SIGNATURE', legacy_id::text from manufacturer where legacy_id is not null and signature_key is not null;

-- While v2 is still in use both applications hand out ids. v3 continues from 100000, so rows that are new in v2
-- can keep their id: the QR codes printed by v2 contain it.
select setval(pg_get_serial_sequence('manufacturer', 'id'), greatest(100000, (select max(id) + 1 from manufacturer)), false);
select setval(pg_get_serial_sequence('product', 'id'), greatest(100000, (select max(id) + 1 from product)), false);
select setval(pg_get_serial_sequence('product_unit', 'id'), greatest(100000, (select max(id) + 1 from product_unit)), false);
select setval(pg_get_serial_sequence('declaration', 'id'), greatest(100000, (select max(id) + 1 from declaration)), false);
select setval(pg_get_serial_sequence('technical_document', 'id'), greatest(100000, (select max(id) + 1 from technical_document)), false);
