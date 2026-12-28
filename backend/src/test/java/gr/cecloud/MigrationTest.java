package gr.cecloud;

import gr.cecloud.migration.LegacyImporter;
import gr.cecloud.migration.MigrationReport;
import gr.cecloud.support.IntegrationTest;
import gr.cecloud.support.Session;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the importer against a small synthetic legacy database (same table shapes as the v2 dump, invented
 * people). File copying is off: it needs the buckets and is checked by the real run (docs/MIGRATION.md).
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class MigrationTest extends IntegrationTest {

    static final String LEGACY_PASSWORD = "Legacy-Passw0rd-1";

    @Autowired
    LegacyImporter importer;

    JdbcClient legacy;
    MigrationReport report;

    @BeforeAll
    void createLegacyDatabase() {
        jdbc.sql("drop database if exists legacy_fixture").update();
        jdbc.sql("create database legacy_fixture").update();
        legacy = JdbcClient.create(new DriverManagerDataSource(databaseUrl("legacy_fixture"), databaseUser(),
                databasePassword()));
        // $2y$ is what most legacy hashes use (PHP-era BCrypt); Spring must accept it
        String hash = new BCryptPasswordEncoder().encode(LEGACY_PASSWORD).replaceFirst("^\\$2a\\$", "\\$2y\\$");
        String admin = "a0000000-0000-0000-0000-000000000001";
        String client = "a0000000-0000-0000-0000-000000000002";
        String noAccount = "a0000000-0000-0000-0000-000000000003";
        for (String sql : new String[]{
                """
                create table account (id bigint primary key, userid uuid not null, afm varchar(255) default '' not null,
                  business_name varchar(255) default '' not null, country varchar(255) default 'GR' not null,
                  city varchar(255) default '' not null, address varchar(255) default '' not null,
                  address_number varchar(255) default '' not null, doi varchar(255) default '' not null,
                  phone varchar(255) default '' not null, logo varchar(255) default '', signature varchar(255) default '',
                  has_accepted_terms boolean default false not null, zip_code varchar(255) default '' not null,
                  language varchar(255) default 'GR' not null)""",
                "create table cecloudv2_user (id uuid primary key, username varchar(250) not null, password varchar(255), enabled boolean default true)",
                "create table authority (id bigint primary key, authority_code varchar(255) not null)",
                "create table user_authority (cecloudv2_user uuid not null, authority bigint not null)",
                "create table machine (id bigint primary key, account bigint not null, name varchar(255) not null, directive bigint not null, standard varchar(255) default '' not null, additional_directives varchar(1000))",
                "create table serial_number (id bigint primary key, machine bigint not null, sn varchar(255) not null, type varchar(1000))",
                """
                create table doc (id bigint primary key, issuance_date date not null, production_date date not null,
                  production_manager varchar(255) not null, serial_number bigint not null,
                  signature_location varchar(255) default '-' not null, lifting_machine_usage_location varchar(1000),
                  accredited_body varchar(1000), accessories_description varchar(1000),
                  conformity_assessment_procedure varchar(1000), beneficiary_name varchar(1000))""",
                """
                create table doc_configuration (account bigint not null, signature_location varchar(255) default '-' not null,
                  lifting_machine_usage_location varchar(1000), accredited_body varchar(1000),
                  accessories_description varchar(1000), conformity_assessment_procedure varchar(1000))""",
                "create table machine_file_subtype (id bigint primary key, machine_file_type varchar(255) not null, code varchar(255) not null)",
                """
                create table machine_file (id bigint primary key, machine bigint not null, s3_key varchar(255) not null,
                  original_file_name varchar(255) not null, url varchar(255) not null, content_type varchar(255) not null,
                  size bigint not null, sub_type bigint not null)""",
                "insert into authority values (1, 'ADMIN')",
                "insert into machine_file_subtype values (7, 'PRESET', 'USAGE_MANUALS'), (27, 'MANUAL', 'PHOTOS')",
                "insert into account (id, userid, afm, business_name, city, address, address_number, doi, zip_code, has_accepted_terms, language) values "
                        + "(900001, '" + client + "', '123456789', 'ΔΟΚΙΜΗ ΜΗΧΑΝΙΚΗ', 'ΚΙΛΚΙΣ', 'ΟΔΟΣ', '1', 'ΚΙΛΚΙΣ', '61100', true, 'GR'), "
                        + "(900002, 'a0000000-0000-0000-0000-000000000009', '', 'ΧΩΡΙΣ ΧΡΗΣΤΗ', '', '', '', '', '', false, 'EN')",
                "insert into cecloudv2_user values ('" + admin + "', 'legacy-admin', '" + hash + "', true), "
                        + "('" + client + "', 'Mixed.Case.Client', '" + hash + "', true), "
                        + "('" + noAccount + "', 'no-account', '" + hash + "', true)",
                "insert into user_authority values ('" + admin + "', 1)",
                "insert into doc_configuration values (900001, 'ΚΙΛΚΙΣ', 'Εργοστάσιο', '-', null, 'Εσωτερικός έλεγχος')",
                "insert into machine values (900001, 900001, 'ΠΡΕΣΣΑ Π-1', 1, 'EN ISO 12100:2010', '2014/30/EU'), "
                        + "(900002, 900002, 'ΠΑΛΙΑ ΜΗΧΑΝΗ', 2, '', null)",
                "insert into serial_number values (900001, 900001, 'P1-0001', 'P-1'), (900002, 900001, '900002', '900002'), "
                        + "(900003, 900002, '900003', null)",
                "insert into doc values (900001, '2026-03-10', '2026-03-01', 'Γ. Δοκιμαστής', 900001, 'ΚΙΛΚΙΣ', 'Εργοστάσιο', '-', null, 'Εσωτερικός έλεγχος', 'Πελάτης Α')",
                "insert into machine_file values (900001, 900001, 'test/1/machines/900001/PRESET/USAGE_MANUALS/manual.pdf', 'manual.pdf', "
                        + "'https://legacy.invalid/manual.pdf', 'application/pdf', 1234, 7)"}) {
            legacy.sql(sql).update();
        }
        report = importer.run(legacy, false);
    }

    // the client account's public id is the legacy user id (account.userid)
    static final String CLIENT_USER_ID = "a0000000-0000-0000-0000-000000000002";

    @Test
    @Order(1)
    void everyLegacyRowIsImported() {
        assertThat(report.failed()).as(report.issues().toString()).isFalse();
        report.counts().forEach((entity, c) -> {
            if (!entity.startsWith("logo") && !entity.startsWith("signature")) {
                assertThat(c.imported()).as(entity).isEqualTo(c.source());
            }
        });
        assertThat(report.counts().get("login (cecloudv2_user)").imported()).isEqualTo(3);
        assertThat(report.issues()).extracting(MigrationReport.Issue::reason)
                .anyMatch(r -> r.contains("login without a business profile"))
                .anyMatch(r -> r.contains("business profile without a login"));
    }

    @Test
    @Order(2)
    void dataIsMappedAsInLegacy() {
        var m = jdbc.sql("select public_id::text, vat_number, tax_office, postal_code, language, terms_accepted from manufacturer where id = 900001")
                .query((rs, n) -> Map.of("publicId", rs.getString(1), "vat", rs.getString(2), "doi", rs.getString(3),
                        "zip", rs.getString(4), "lang", rs.getString(5), "terms", rs.getBoolean(6))).single();
        assertThat(m).containsEntry("publicId", CLIENT_USER_ID).containsEntry("vat", "123456789")
                .containsEntry("doi", "ΚΙΛΚΙΣ").containsEntry("zip", "61100").containsEntry("lang", "el")
                .containsEntry("terms", true);
        assertThat(jdbc.sql("select language from manufacturer where id = 900002").query(String.class).single())
                .isEqualTo("en");
        assertThat(jdbc.sql("select role from app_user where username = 'legacy-admin'").query(String.class).single())
                .isEqualTo("ADMIN");
        var d = jdbc.sql("""
                select d.signatory_name, d.beneficiary_name, d.fields::text, t.version, a.code from declaration d
                join declaration_template t on t.id = d.template_id join legal_act a on a.id = t.legal_act_id
                where d.id = 900001""").query((rs, n) -> new String[]{rs.getString(1), rs.getString(2),
                rs.getString(3), rs.getString(4), rs.getString(5)}).single();
        assertThat(d[0]).isEqualTo("Γ. Δοκιμαστής");
        assertThat(d[1]).isEqualTo("Πελάτης Α");
        assertThat(d[2]).contains("\"liftingMachineUsageLocation\"").contains("\"conformityAssessmentProcedure\"")
                .doesNotContain("accessoriesDescription");
        assertThat(d[3]).isEqualTo("1");
        assertThat(d[4]).isEqualTo("MR_2023_1230");
        assertThat(jdbc.sql("select a.code from product p join legal_act a on a.id = p.legal_act_id where p.id = 900002")
                .query(String.class).single()).isEqualTo("MD_2006_42");
        assertThat(jdbc.sql("select c.code from technical_document t join document_category c on c.id = t.category_id where t.id = 900001")
                .query(String.class).single()).isEqualTo("USAGE_MANUALS");
    }

    @Test
    @Order(3)
    void migratedClientLogsInWithItsOldPasswordWhateverTheCase() {
        Session s = session().loggedIn("mixed.case.client", LEGACY_PASSWORD);
        var products = expect(200, s.get("/api/products")).json();
        assertThat(products.get("total").asInt()).isEqualTo(1);
        var declaration = expect(200, s.get("/api/units/900001/declaration")).json();
        assertThat(declaration.get("migrated").asBoolean()).isTrue();
        expect(200, s.get("/api/units/900001/declaration.pdf"));
    }

    @Test
    @Order(4)
    void printedQrCodesResolve() {
        Session anon = session();
        String legacyApi = "/api/external/users/" + CLIENT_USER_ID + "/machines/900001";
        assertThat(anon.get(legacyApi + "/serial-numbers/900001/doc").text()).isEqualTo("true");
        assertThat(anon.get(legacyApi + "/serial-numbers/900002/doc").text()).isEqualTo("false");
        expect(200, anon.get(legacyApi + "/serial-numbers/900001/doc/pdf"));
        var files = expect(200, anon.get(legacyApi)).json();
        assertThat(files.get("usageManual").get(0).get("fileName").asString()).isEqualTo("manual.pdf");
        // file content is not part of this test (no bucket): listed, download is "not found"
        assertThat(anon.get(files.get("usageManual").get(0).get("url").asString()).status()).isEqualTo(404);
    }

    @Test
    @Order(5)
    void newRowsContinueAfterTheLegacyIds() {
        Session admin = admin();
        var p = expect(200, admin.post("/api/admin/manufacturers/900001/products",
                Map.of("name", "ΝΕΟ ΠΡΟΪΟΝ", "legalActCode", "MR_2023_1230")));
        assertThat(p.json().get("id").asLong()).isGreaterThan(900002);
    }

    @Test
    @Order(6)
    void runningAgainChangesNothing() {
        long before = jdbc.sql("select count(*) from app_user").query(Long.class).single();
        MigrationReport again = importer.run(legacy, false);
        assertThat(again.failed()).isFalse();
        assertThat(jdbc.sql("select count(*) from app_user").query(Long.class).single()).isEqualTo(before);
    }

    @Test
    @Order(7)
    void laterRunsAddOnlyWhatIsNewInV2() {
        String newUser = "a0000000-0000-0000-0000-000000000004";
        for (String sql : new String[]{
                "insert into cecloudv2_user values ('" + newUser + "', 'later-client', 'x', true)",
                "insert into account (id, userid, business_name) values (900003, '" + newUser + "', 'ΑΡΓΟΤΕΡΑ ΑΕ')",
                "insert into machine values (900013, 900003, 'ΝΕΑ ΜΗΧΑΝΗ', 1, 'EN 1', null)",
                // reserved earlier, completed since
                "update serial_number set sn = 'P1-0002', type = 'P-1' where id = 900002",
                "insert into doc values (900002, '2026-04-10', '2026-04-01', 'Γ. Δοκιμαστής', 900002, 'ΚΙΛΚΙΣ', null, null, null, null, null)",
                // edits of what v3 already has are not copied
                "update machine set name = 'ΑΛΛΟ ΟΝΟΜΑ' where id = 900001",
                "update serial_number set sn = 'CHANGED' where id = 900001",
                "insert into serial_number values (900014, 900013, 'N-1', null)"}) {
            legacy.sql(sql).update();
        }
        // deleted in v3 since the first import
        jdbc.sql("delete from product where id = 900002").update();
        // v3 used this id in the meantime (another client's unit)
        Client other = newClient(admin());
        jdbc.sql("""
                insert into product (id, manufacturer_id, name, legal_act_id) overriding system value
                select 900013, ?, 'v3', id from legal_act where code = 'MR_2023_1230'""").param(other.manufacturerId()).update();
        jdbc.sql("insert into product_unit (id, product_id, serial_number) overriding system value values (900014, 900013, 'v3')").update();

        MigrationReport dry = importer.run(legacy, true);
        assertThat(dry.row("product: added")).isEqualTo(1);
        assertThat(count("select count(*) from manufacturer where legacy_id = 900003")).isZero();

        MigrationReport r = importer.run(legacy, false);
        assertThat(r.failed()).as(r.issues().toString()).isFalse();
        assertThat(r.row("manufacturer: added")).isEqualTo(1);
        assertThat(r.row("login: added")).isEqualTo(1);
        assertThat(r.row("product: added")).isEqualTo(1);
        assertThat(r.row("product: deleted in v3, left out")).isEqualTo(1);
        assertThat(r.row("unit: added")).isEqualTo(1);
        assertThat(r.row("unit: placeholder replaced by its serial number")).isEqualTo(1);
        assertThat(r.row("declaration: added")).isEqualTo(1);
        assertThat(jdbc.sql("select name from product where id = 900001").query(String.class).single()).isEqualTo("ΠΡΕΣΣΑ Π-1");
        assertThat(jdbc.sql("select string_agg(serial_number, ',' order by id) from product_unit where legacy_id in (900001, 900002)")
                .query(String.class).single()).isEqualTo("P1-0001,P1-0002");

        // the QR code printed by v2 finds the new unit although both its ids were taken
        Session anon = session();
        var page = expect(200, anon.get("/api/public/units/" + newUser + "/900013/900014")).json();
        assertThat(page.get("productName").asString()).isEqualTo("ΝΕΑ ΜΗΧΑΝΗ");
        assertThat(page.get("serialNumber").asString()).isEqualTo("N-1");
        assertThat(anon.get("/api/external/users/" + newUser + "/machines/900013/serial-numbers/900014/doc").text())
                .isEqualTo("false");
        assertThat(expect(200, anon.get("/api/public/units/" + other.publicId() + "/900013/900014")).json()
                .get("productName").asString()).isEqualTo("v3");

        MigrationReport again = importer.run(legacy, false);
        assertThat(again.rows().keySet()).noneMatch(k -> k.endsWith(": added") || k.contains("replaced"));
    }

    @Test
    @Order(8)
    void aClientThatV3AlreadyHasIsLinkedAndItsV2QrCodeWorks() {
        Client known = newClient(admin());
        String userId = "a0000000-0000-0000-0000-000000000005";
        legacy.sql("insert into cecloudv2_user values ('" + userId + "', '" + known.username().toUpperCase() + "', 'x', true)").update();
        legacy.sql("insert into account (id, userid, business_name) values (900005, '" + userId + "', 'ΜΗΧΑΝΟΥΡΓΙΚΗ " + known.username() + "')").update();
        legacy.sql("insert into machine values (900005, 900005, 'ΤΟΡΝΟΣ', 1, 'EN 1', null)").update();
        legacy.sql("insert into serial_number values (900005, 900005, 'T-1', null)").update();
        MigrationReport r = importer.run(legacy, false);
        assertThat(r.row("manufacturer: added")).isZero();
        assertThat(count("select manufacturer_id from product where legacy_id = 900005")).isEqualTo(known.manufacturerId());
        for (String id : new String[]{userId, known.publicId()}) {
            expect(200, session().get("/api/public/units/" + id + "/900005/900005"));
        }
        // its v3 password still works
        session().loggedIn(known.username(), known.password());
    }

    @Test
    @Order(9)
    void theAdministratorChecksAndImportsFromTheApp() throws InterruptedException {
        String userId = "a0000000-0000-0000-0000-000000000006";
        legacy.sql("insert into cecloudv2_user values ('" + userId + "', 'from-the-app', 'x', true)").update();
        legacy.sql("insert into account (id, userid, business_name) values (900006, '" + userId + "', 'ΑΠΟ ΤΗΝ ΕΦΑΡΜΟΓΗ')").update();
        Session admin = admin();

        var check = runFromApp(admin, true);
        assertThat(check.get("state").asString()).isEqualTo("DONE");
        assertThat(added(check, "manufacturer")).isEqualTo(1);
        assertThat(count("select count(*) from manufacturer where legacy_id = 900006")).isZero();

        var done = runFromApp(admin, false);
        assertThat(done.get("state").asString()).isEqualTo("DONE");
        assertThat(done.get("dryRun").asBoolean()).isFalse();
        assertThat(added(done, "manufacturer")).isEqualTo(1);
        assertThat(count("select count(*) from manufacturer where legacy_id = 900006")).isEqualTo(1);

        assertThat(added(runFromApp(admin, false), "manufacturer")).isZero();
    }

    @Test
    @Order(10)
    void onlyAdministratorsAndOnlyConfiguredSources() {
        String path = "/api/admin/migration";
        var body = Map.of("source", "V2", "dryRun", true);
        assertThat(session().get(path).status()).isEqualTo(401);
        assertThat(session().post(path, body).status()).isEqualTo(401);
        Client c = newClient(admin());
        Session client = session().loggedIn(c.username(), c.password());
        assertThat(client.get(path).status()).isEqualTo(403);
        assertThat(client.post(path, body).status()).isEqualTo(403);
        var old = admin().post(path, Map.of("source", "OLD", "dryRun", true));
        assertThat(old.status()).isEqualTo(422);
        assertThat(old.json().get("code").asString()).isEqualTo("migration.notConfigured");
        // an import is never started because the choice was left out
        assertThat(admin().post(path, Map.of("source", "V2")).status()).isEqualTo(400);
    }

    private tools.jackson.databind.JsonNode runFromApp(Session admin, boolean dryRun) throws InterruptedException {
        expect(202, admin.post("/api/admin/migration", Map.of("source", "V2", "dryRun", dryRun)));
        for (int i = 0; i < 300; i++) {
            var run = expect(200, admin.get("/api/admin/migration")).json().get("run");
            if (!run.get("state").asString().equals("RUNNING")) {
                return run;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("the import did not finish");
    }

    private static long added(tools.jackson.databind.JsonNode run, String entity) {
        for (var row : run.get("rows")) {
            if (row.get("entity").asString().equals(entity)) {
                return row.get("added").asLong();
            }
        }
        return 0;
    }

    private long count(String sql) {
        return jdbc.sql(sql).query(Long.class).single();
    }
}
