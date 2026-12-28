package gr.cecloud;

import gr.cecloud.migration.OldFiles;
import gr.cecloud.migration.OldImportReport;
import gr.cecloud.migration.OldImporter;
import gr.cecloud.migration.OldSource;
import gr.cecloud.support.IntegrationTest;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** The repeatable import of the oldest CE Cloud, on invented records of the same shape. */
class OldMigrationTest extends IntegrationTest {

    @Autowired
    OldImporter importer;

    final List<Document> users = new ArrayList<>();
    final List<Document> machines = new ArrayList<>();
    final Map<String, byte[]> bucket = new HashMap<>();

    OldImportReport run(boolean dryRun) {
        var files = new OldFiles() {
            public Map<String, Long> list(String prefix) {
                Map<String, Long> l = new HashMap<>();
                bucket.forEach((k, v) -> l.put(k, (long) v.length));
                return l;
            }

            public Optional<Content> open(String key) {
                return Optional.ofNullable(bucket.get(key)).map(b -> new Content(b, "application/pdf"));
            }
        };
        OldImportReport r = importer.run(() -> OldSource.of(users, machines), files, Map.of(), dryRun, true, 0);
        assertThat(r.failed()).as("%s", r.issues()).isFalse();
        return r;
    }

    Document user(String username, String business) {
        Document u = new Document("_id", new ObjectId()).append("username", username).append("bussinesName", business)
                .append("AFM", "").append("DOI", "").append("address", "Οδός 1").append("phone", "2310000000")
                .append("logo", "").append("signature", "");
        users.add(u);
        return u;
    }

    Document machine(Document user, String name, String directive, String standard, Document... units) {
        Document m = new Document("_id", new ObjectId()).append("userID", user.get("_id").toString())
                .append("name", name).append("type", "").append("standard", standard)
                .append("variableFiles", new ArrayList<>(List.of(units)));
        if (directive != null) {
            m.append("directive", directive);
        }
        machines.add(m);
        return m;
    }

    static Document unit(String serial, String signatory, String issued) {
        Date d = Date.from(Instant.parse(issued));
        return new Document("_id", new ObjectId()).append("serialNumber", serial).append("declarationOfCompliance",
                new Document("fileCode", "").append("data", new Document("issueDate", d).append("productionDate", d)
                        .append("productionManager", signatory)));
    }

    void manual(Document machine, String filename, boolean inBucket) {
        String key = "legacy/drive/" + machine.get("userID") + "/machines/" + machine.get("_id") + "/" + filename;
        if (inBucket) {
            bucket.put(key, ("%PDF " + filename).getBytes(StandardCharsets.UTF_8));
        }
        Document files = machine.get("fixedFiles", new Document());
        Document manuals = files.get("manuals", new Document("links", new ArrayList<>()));
        List<Object> links = new ArrayList<>(manuals.getList("links", Object.class));
        links.add("https://ce-cloud-s3.nyc3.digitaloceanspaces.com/" + key);
        machine.put("fixedFiles", files.append("manuals", new Document("links", links)));
    }

    long count(String sql, Object... params) {
        return jdbc.sql(sql).params(params).query(Long.class).single();
    }

    long target(String entity, Document old) {
        return count("select target_id from old_import where entity = ? and old_id = ?", entity, old.get("_id").toString());
    }

    @Test
    void addsOnlyWhatIsMissingAndCanRunAgain() {
        Client known = newClient(admin());
        Document existing = user(known.username().toUpperCase(), "Μηχανουργική " + known.username() + " ΑΕ");
        Document fresh = user(unique("old"), "ΝΕΑ ΕΤΑΙΡΙΑ " + unique("x"));
        Document u1 = unit("SN-1", "Α. Τεχνίτης", "2023-03-31T22:30:00Z");
        Document u2 = unit("SN-2", "", "2024-01-01T10:00:00Z");
        Document m1 = machine(existing, "Πρέσα", null, "EN ISO 12100:2010", u1, u2,
                unit("SN-1", "", "2024-05-05T10:00:00Z"), unit(" ", "x", "2024-05-05T10:00:00Z"));
        Document m2 = machine(fresh, "Πίνακας", "2014/35/ΕU ,2011/65/ΕU", "EN 61439", unit("P-1", "Β", "2025-06-01T10:00:00Z"));
        Document unknownAct = machine(fresh, "Λέβητας", "2009/125 EC", "EN 303-5", unit("L-1", "Γ", "2025-06-01T10:00:00Z"));
        manual(m1, "Εγχειρίδιο χρήσης.pdf", true);
        manual(m1, "lost.pdf", false);

        long productsBefore = count("select count(*) from product");
        OldImportReport dry = run(true);
        assertThat(dry.count("unit: added")).isEqualTo(3);
        assertThat(count("select count(*) from product")).isEqualTo(productsBefore);

        OldImportReport first = run(false);
        assertThat(first.count("manufacturer: added")).isEqualTo(1);
        assertThat(first.count("product: added")).isEqualTo(2);
        assertThat(first.count("unit: added")).isEqualTo(3);
        assertThat(first.count("unit: repeated serial number, left out")).isEqualTo(1);
        assertThat(first.count("unit: no serial number, left out")).isEqualTo(1);
        assertThat(first.count("declaration: added")).isEqualTo(2);
        assertThat(first.count("document: added")).isEqualTo(1);
        assertThat(first.count("document: file not in the old bucket")).isEqualTo(1);
        assertThat(first.issues()).anyMatch(i -> i.legacyId().equals(unknownAct.get("_id").toString()));

        assertThat(target("MANUFACTURER", existing)).isEqualTo(known.manufacturerId());
        // local date in Greece, although it is still 31 March in UTC
        assertThat(jdbc.sql("""
                select d.issue_date || ' ' || d.signatory_name || ' ' || a.code from declaration d
                join declaration_template t on t.id = d.template_id join legal_act a on a.id = t.legal_act_id
                where d.unit_id = ?""").param(target("UNIT", u1)).query(String.class).single())
                .isEqualTo("2023-04-01 Α. Τεχνίτης MD_2006_42");
        assertThat(jdbc.sql("select a.code || '|' || additional_legislation from product p join legal_act a on a.id = p.legal_act_id where p.id = ?")
                .param(target("PRODUCT", m2)).query(String.class).single()).isEqualTo("LVD_2014_35|2011/65/ΕU");
        // the client sees its unit, the declaration PDF and the file
        var client = session().loggedIn(known.username(), known.password());
        expect(200, client.get("/api/units/" + target("UNIT", u1) + "/declaration.pdf"));
        assertThat(jdbc.sql("select original_filename from technical_document where product_id = ?")
                .param(target("PRODUCT", m1)).query(String.class).single()).isEqualTo("Εγχειρίδιο χρήσης.pdf");

        // nothing new: nothing added
        OldImportReport second = run(false);
        for (String entity : List.of("manufacturer", "product", "unit", "declaration", "document")) {
            assertThat(second.count(entity + ": added")).as(entity).isZero();
        }

        // later: a new unit, a unit that got its declaration, a new file; a product deleted in v3 stays deleted
        m1.getList("variableFiles", Document.class).add(unit("SN-3", "Δ", "2026-02-02T10:00:00Z"));
        u2.get("declarationOfCompliance", Document.class).put("fileCode", "abc");
        manual(m1, "v2.pdf", true);
        jdbc.sql("delete from product where id = ?").param(target("PRODUCT", m2)).update();
        jdbc.sql("update product set standards = 'edited in v3' where id = ?").param(target("PRODUCT", m1)).update();
        OldImportReport third = run(false);
        assertThat(third.count("unit: added")).isEqualTo(1);
        assertThat(third.count("declaration: added")).isEqualTo(2);
        assertThat(third.count("document: added")).isEqualTo(1);
        assertThat(third.count("product: added")).isZero();
        assertThat(third.count("product: deleted in v3, left out")).isEqualTo(1);
        assertThat(jdbc.sql("select standards from product where id = ?").param(target("PRODUCT", m1))
                .query(String.class).single()).isEqualTo("edited in v3");
    }

    @Test
    void readsThePostgresDatabaseOfTheOldApplication() {
        jdbc.sql("drop database if exists old_fixture").update();
        jdbc.sql("create database old_fixture").update();
        var old = JdbcClient.create(new DriverManagerDataSource(databaseUrl("old_fixture"), databaseUser(), databasePassword()));
        String userId = new ObjectId().toString();
        String machineId = new ObjectId().toString();
        String unitId = new ObjectId().toString();
        String username = unique("pg");
        String link = "https://ce-cloud-s3.nyc3.digitaloceanspaces.com/legacy/drive/" + userId + "/machines/" + machineId
                + "/0f8fad5b-d9cb-469f-a165-70867728950e/%CE%A3%CF%87%CE%AD%CE%B4%CE%B9%CE%BF%201.pdf";
        // same shape as backend/db/schema.sql of the old application
        for (String sql : new String[]{
                """
                create table users (id text primary key, username text not null, password_hash text not null, is_admin boolean,
                  bussines_name text, afm text, doi text, address text, phone text, email text, logo text, signature text)""",
                "create table machines (id text primary key, user_id text, name text, type text, serial_number text, standard text, directive text)",
                """
                create table machine_files (id bigint generated always as identity, machine_id text not null, file_type text not null,
                  file_mode text not null, url text not null)""",
                """
                create table variable_files (id text primary key, machine_id text not null, position integer not null, serial_number text,
                  declaration_issue_date timestamptz, declaration_production_date timestamptz,
                  declaration_production_manager text, declaration_file_code text)""",
                "insert into users (id, username, password_hash, is_admin, bussines_name) values ('" + userId + "', '" + username + "', 'x', null, 'ΠΑΛΙΑ ΑΕ')",
                "insert into users (id, username, password_hash, is_admin) values ('" + new ObjectId() + "', '" + unique("boss") + "', 'x', true)",
                "insert into machines values ('" + machineId + "', '" + userId + "', 'Πρέσα', 'Τ1', null, 'EN 1', null)",
                "insert into machine_files (machine_id, file_type, file_mode, url) values ('" + machineId + "', 'manualFiles', 'designs', '" + link + "')",
                "insert into variable_files values ('" + unitId + "', '" + machineId + "', 0, 'S-1', '2023-03-31T22:30:00Z', null, 'Α. Τεχνίτης', null), "
                        + "('" + new ObjectId() + "', '" + machineId + "', 1, 'S-2', now(), now(), null, null)"}) {
            old.sql(sql).update();
        }
        bucket.put("legacy/drive/" + userId + "/machines/" + machineId + "/0f8fad5b-d9cb-469f-a165-70867728950e/Σχέδιο 1.pdf",
                "%PDF".getBytes(StandardCharsets.UTF_8));

        OldSource source = OldSource.postgres(databaseUrl("old_fixture"), databaseUser(), databasePassword());
        assertThat(source.users().toString()).doesNotContain("password");
        users.addAll(source.users());
        machines.addAll(source.machines());
        OldImportReport r = run(false);

        assertThat(r.count("manufacturer: added")).isEqualTo(1);
        assertThat(r.count("manufacturer: unclear, left out")).as("administrator").isEqualTo(1);
        assertThat(r.count("unit: added")).isEqualTo(2);
        assertThat(r.count("declaration: added")).isEqualTo(1);
        assertThat(jdbc.sql("""
                select p.name || '|' || u.serial_number || '|' || d.issue_date || '|' || d.signatory_name from declaration d
                join product_unit u on u.id = d.unit_id join product p on p.id = u.product_id
                where u.id = (select target_id from old_import where entity = 'UNIT' and old_id = ?)""")
                .param(unitId).query(String.class).single()).isEqualTo("Πρέσα Τ1|S-1|2023-04-01|Α. Τεχνίτης");
        assertThat(jdbc.sql("""
                select t.original_filename || '|' || c.code from technical_document t join document_category c on c.id = t.category_id
                where t.product_id = (select target_id from old_import where entity = 'PRODUCT' and old_id = ?)""")
                .param(machineId).query(String.class).single()).isEqualTo("Σχέδιο 1.pdf|DESIGNS");
        assertThat(run(false).count("unit: added")).isZero();
    }

    @Test
    void unitsNeverJoinAProductWithOtherStandards() {
        Client known = newClient(admin());
        Document user = user(known.username(), "Μηχανουργική " + known.username());
        Document a = machine(user, "Κόφτης", null, "EN 1", unit("1", "x", "2024-01-01T10:00:00Z"));
        Document same = machine(user, "Κόφτης", "2006/42/ΕC", "EN 1", unit("2", "x", "2024-01-01T10:00:00Z"));
        Document other = machine(user, "Κόφτης", null, "EN 2", unit("3", "x", "2024-01-01T10:00:00Z"));
        run(false);
        assertThat(target("PRODUCT", same)).isEqualTo(target("PRODUCT", a));
        assertThat(jdbc.sql("select name || '|' || standards from product where id = ?").param(target("PRODUCT", other))
                .query(String.class).single()).isEqualTo("Κόφτης (2)|EN 2");
    }

    @Test
    void anAccountWithTheSameUsernameButAnotherBusinessIsNotTouched() {
        Client known = newClient(admin());
        Document user = user(known.username(), "ΞΕΝΗ");
        machine(user, "Τόρνος", null, "EN 1", unit("1", "x", "2024-01-01T10:00:00Z"));
        OldImportReport r = run(false);
        assertThat(r.count("manufacturer: unclear, left out")).isEqualTo(1);
        assertThat(count("select count(*) from product where manufacturer_id = ?", known.manufacturerId())).isZero();
    }

    @Test
    void aLoginWithoutABusinessGetsItsBusiness() {
        String username = unique("nobusiness");
        long login = expect(200, admin().post("/api/admin/users", Map.of("username", username,
                "password", "Client-Passw0rd-9"))).json().get("id").asLong();
        Document user = user(username, "ΕΤΑΙΡΙΑ");
        assertThat(run(false).count("manufacturer: added")).isEqualTo(1);
        assertThat(count("select manufacturer_id from app_user where id = ?", login))
                .isEqualTo(target("MANUFACTURER", user));
    }
}
