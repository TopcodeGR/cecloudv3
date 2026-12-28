package gr.cecloud.migration;

import gr.cecloud.common.Json;
import gr.cecloud.legalact.LegalAct;
import gr.cecloud.legalact.LegalActRepository;
import gr.cecloud.rules.DeclarationTemplate;
import gr.cecloud.rules.RuleService;
import gr.cecloud.storage.BlobStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Date;
import java.time.Duration;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Brings over what is missing from CE Cloud v2, and can be run again while v2 is still in use.
 * <ol>
 * <li>Database step, in one transaction: manufacturers (v2 account), logins, declaration defaults, products
 * (machine), units (serial number), declarations (doc) and documents (machine file). Table {@code legacy_import}
 * remembers every v2 record already taken. A row keeps its v2 id unless v3 already uses it, and the
 * manufacturer's public id is the v2 {@code account.userid}, so printed QR codes resolve to the same unit.
 * Password hashes are copied as they are, never looked at.</li>
 * <li>File step, after the commit and safe to repeat: documents, logos and signatures are copied into the v3
 * storage under new private keys. The v2 bucket is only read (see {@link LegacyBucket}).</li>
 * </ol>
 * Rows already in v3 are not changed, with one exception: a unit that still has its placeholder serial number and
 * no declaration takes the serial number given to it in v2 since. Runs with profile {@code migration} and exits.
 */
@Component
public class LegacyImporter {

    private static final Logger log = LoggerFactory.getLogger(LegacyImporter.class);
    private static final int MAX_IMAGE_BYTES = 5 * 1024 * 1024;
    private static final List<String> FIELD_COLUMNS = List.of(
            "lifting_machine_usage_location", "accredited_body", "accessories_description",
            "conformity_assessment_procedure");

    record DocFile(long id, long productId, String key, String legacyKey, String contentType, long size) {
    }

    private final MigrationProperties props;
    private final JdbcClient target;
    private final TransactionTemplate tx;
    private final RuleService rules;
    private final LegalActRepository legalActs;
    private final BlobStorage storage;
    private final Json json;
    private final gr.cecloud.config.AppProperties app;

    public LegacyImporter(MigrationProperties props, JdbcClient target, TransactionTemplate tx, RuleService rules,
                          LegalActRepository legalActs, BlobStorage storage, Json json,
                          gr.cecloud.config.AppProperties app) {
        this.app = app;
        this.props = props;
        this.target = target;
        this.tx = tx;
        this.rules = rules;
        this.legalActs = legalActs;
        this.storage = storage;
        this.json = json;
    }

    /** Runs against the configured legacy database (profile migration). */
    public MigrationReport run() {
        return run(props.dryRun());
    }

    /** The same, with the choice between check and import made by the caller (admin app). */
    public MigrationReport run(boolean dryRun) {
        return run(JdbcClient.create(source(props)), dryRun);
    }

    private static DriverManagerDataSource source(MigrationProperties props) {
        return source(props.sourceUrl(), props.sourceUsername(), props.sourcePassword());
    }

    /** An old database (JDBC URL, or postgresql://user:password@host:port/database), in sessions that refuse to write. */
    static DriverManagerDataSource source(String url, String username, String password) {
        if (!url.startsWith("jdbc:")) {
            URI uri = URI.create(url);
            String[] user = uri.getRawUserInfo().split(":", 2);
            username = URLDecoder.decode(user[0].replace("+", "%2B"), StandardCharsets.UTF_8);
            password = URLDecoder.decode(user[1].replace("+", "%2B"), StandardCharsets.UTF_8);
            url = "jdbc:postgresql://" + uri.getHost() + ":" + (uri.getPort() < 0 ? 5432 : uri.getPort())
                    + uri.getRawPath() + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery());
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(url, username, password);
        java.util.Properties readOnly = new java.util.Properties();
        readOnly.setProperty("readOnly", "true");
        readOnly.setProperty("readOnlyMode", "always");
        ds.setConnectionProperties(readOnly);
        return ds;
    }

    /** Runs the import; failures are recorded in the report ({@link MigrationReport#failed()}). */
    public MigrationReport run(JdbcClient source, boolean dryRun) {
        MigrationReport report = new MigrationReport();
        report.dryRun = dryRun;
        try {
            guardTargetBucket();
            tx.executeWithoutResult(s -> {
                importDatabase(source, report);
                if (dryRun) {
                    s.setRollbackOnly();
                }
            });
            if (!dryRun) {
                continueIds();
            }
            if (props.copyFiles() && !dryRun) {
                copyFiles(source, report);
            }
            reconcile(source, report);
        } catch (RuntimeException e) {
            log.error("migration failed; the database step was rolled back if it had started", e);
            report.issue("migration", "-", "FAILED: " + e);
            report.failed = true;
        } finally {
            report.finishedAt = java.time.Instant.now();
            writeReport(report);
        }
        return report;
    }

    /** The legacy bucket is a read-only source: never accept it, or no bucket at all, as the v3 target. */
    private void guardTargetBucket() {
        var st = app.storage();
        if (!"s3".equals(st.type()) || !props.copyFiles()) {
            return;
        }
        String target = st.s3() == null ? null : st.s3().bucket();
        if (target == null || target.isBlank() || target.equalsIgnoreCase(props.legacyS3().bucket())) {
            throw new IllegalStateException("target bucket must be set and differ from the legacy bucket "
                    + props.legacyS3().bucket());
        }
        log.info("files: read from legacy bucket {} (read only), written to {}", props.legacyS3().bucket(), target);
    }

    // ------------------------------------------------------------------------------------------ database

    /** Same lock as {@link OldImporter}: only one import at a time. */
    static final long LOCK = 7_310_842_001L;

    private static final class ProductRow {
        long id;
        long manufacturerId;
        String name;
        LegalAct act;
        String standards;
        String additional;
        Long legacyId;
    }

    private static final class UnitRow {
        long id;
        long productId;
        String serial;
        boolean declared;
        Long legacyId;

        /** v2 and v3 both reserve units with their id as serial number, to be replaced by the client. */
        boolean placeholder() {
            return serial.equals(String.valueOf(id)) || serial.equals(String.valueOf(legacyId));
        }
    }

    private void importDatabase(JdbcClient src, MigrationReport report) {
        if (!target.sql("select pg_try_advisory_xact_lock(?)").param(LOCK).query(Boolean.class).single()) {
            throw new IllegalStateException("another import is running");
        }
        Map<String, Set<String>> done = new HashMap<>();
        target.sql("select entity, legacy_id from legacy_import").query((rs, n) ->
                done.computeIfAbsent(rs.getString(1), k -> new HashSet<>()).add(rs.getString(2))).list();
        Map<Long, Long> manufacturers = manufacturers(src, done, report);
        defaults(src, done, manufacturers, report);
        Map<Long, ProductRow> products = products(src, done, manufacturers, report);
        Map<Long, UnitRow> units = units(src, done, products, report);
        declarations(src, done, products, units, report);
        documents(src, done, products, report);
        log.info("database step done{}", report.dryRun ? " and rolled back (dry run)" : "");
    }

    private static boolean isDone(Map<String, Set<String>> done, String entity, Object legacyId) {
        return done.getOrDefault(entity, Set.of()).contains(String.valueOf(legacyId));
    }

    private void remember(String entity, Object legacyId) {
        target.sql("insert into legacy_import (entity, legacy_id) values (?, ?) on conflict do nothing")
                .params(entity, String.valueOf(legacyId)).update();
    }

    /** The v2 id if v3 does not use it, otherwise the next v3 id. */
    private long newId(String table, long legacyId) {
        boolean taken = target.sql("select exists (select 1 from " + table + " where id = ?)").param(legacyId)
                .query(Boolean.class).single();
        return !taken ? legacyId : target.sql("select nextval(pg_get_serial_sequence('" + table + "', 'id'))")
                .query(Long.class).single();
    }

    /** Never hand out an id that an imported row has; never go back below the start of v3's own ids. */
    private void continueIds() {
        for (String table : List.of("manufacturer", "product", "product_unit", "declaration", "technical_document")) {
            String sequence = target.sql("select pg_get_serial_sequence('" + table + "', 'id')").query(String.class).single();
            target.sql("select setval('" + sequence + "', m.id) from (select max(id) as id from " + table + ") m, "
                    + sequence + " s where m.id >= s.last_value").query(Long.class).list();
        }
    }

    private static long number(Map<String, Object> row, String column) {
        return ((Number) row.get(column)).longValue();
    }

    private static String text(Map<String, Object> row, String column) {
        return (String) row.get(column);
    }

    // manufacturers (v2 account) and logins (v2 cecloudv2_user + authority)
    private Map<Long, Long> manufacturers(JdbcClient src, Map<String, Set<String>> done, MigrationReport report) {
        record Login(long id, String role, Long manufacturerId, UUID legacyId) {
        }
        Map<Long, Long> byLegacyId = new HashMap<>();
        Map<Long, String> unlinked = new HashMap<>(); // manufacturers that did not come from v2: id -> name
        target.sql("select id, legacy_id, business_name from manufacturer").query((rs, n) -> {
            Long legacyId = rs.getObject(2, Long.class);
            if (legacyId == null) {
                unlinked.put(rs.getLong(1), rs.getString(3));
            } else {
                byLegacyId.put(legacyId, rs.getLong(1));
            }
            return null;
        }).list();
        Map<String, Login> logins = new HashMap<>();
        Map<UUID, Login> loginByLegacyId = new HashMap<>();
        target.sql("select id, role, manufacturer_id, legacy_id, lower(username) from app_user").query((rs, n) -> {
            Login l = new Login(rs.getLong(1), rs.getString(2), rs.getObject(3, Long.class), rs.getObject(4, UUID.class));
            logins.put(rs.getString(5), l);
            if (l.legacyId() != null) {
                loginByLegacyId.put(l.legacyId(), l);
            }
            return null;
        }).list();

        Map<Long, Long> result = new HashMap<>();
        Map<UUID, Long> manufacturerByUser = new HashMap<>();
        Set<UUID> usersWithAccount = new HashSet<>();
        for (var a : src.sql("""
                select a.id, a.userid, afm, business_name, country, city, address, address_number, doi, phone,
                       has_accepted_terms, zip_code, language, u.username
                from account a left join cecloudv2_user u on u.id = a.userid order by a.id""").query().listOfRows()) {
            long legacyId = number(a, "id");
            UUID userId = (UUID) a.get("userid");
            usersWithAccount.add(userId);
            Long id = byLegacyId.get(legacyId);
            if (id != null) {
                report.add("manufacturer: already in v3");
            } else if (isDone(done, "ACCOUNT", legacyId)) {
                report.add("manufacturer: deleted in v3, left out");
                continue;
            } else {
                Login login = text(a, "username") == null ? null : logins.get(text(a, "username").trim().toLowerCase());
                if (login != null && login.legacyId() == null && login.manufacturerId() != null
                        && unlinked.containsKey(login.manufacturerId())
                        && OldImporter.similar(OldImporter.norm(text(a, "business_name")),
                        OldImporter.norm(unlinked.get(login.manufacturerId())))) {
                    // the same client, already in v3 through the oldest version or entered by hand
                    id = login.manufacturerId();
                    unlinked.remove(id);
                    target.sql("update manufacturer set legacy_id = ? where id = ?").params(legacyId, id).update();
                    target.sql("update app_user set legacy_id = ? where id = ?").params(userId, login.id()).update();
                    remember("USER", userId);
                    done.computeIfAbsent("USER", k -> new HashSet<>()).add(userId.toString());
                    report.add("manufacturer: already in v3");
                } else if (login != null && !userId.equals(login.legacyId())) {
                    report.add("manufacturer: unclear, left out");
                    report.issue("manufacturer", legacyId, "its username belongs to another v3 login; left out with its "
                            + "machines");
                    continue;
                } else {
                    id = newId("manufacturer", legacyId);
                    target.sql("""
                            insert into manufacturer (id, public_id, business_name, vat_number, tax_office, country, city,
                                postal_code, street, street_number, phone, language, terms_accepted, legacy_id)
                            overriding system value values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)""")
                            .params(id, userId, a.get("business_name"), a.get("afm"), a.get("doi"), a.get("country"),
                                    a.get("city"), a.get("zip_code"), a.get("address"), a.get("address_number"),
                                    a.get("phone"), "EN".equalsIgnoreCase(text(a, "language")) ? "en" : "el",
                                    a.get("has_accepted_terms"), legacyId)
                            .update();
                    Login existing = loginByLegacyId.get(userId);
                    if (existing != null) { // the login came earlier, before v2 had its business profile
                        target.sql("update app_user set manufacturer_id = ? where id = ? and manufacturer_id is null")
                                .params(id, existing.id()).update();
                    } else if (text(a, "username") == null) {
                        report.issue("manufacturer", legacyId, "business profile without a login (as in legacy)");
                    }
                    report.add("manufacturer: added");
                }
                remember("ACCOUNT", legacyId);
            }
            result.put(legacyId, id);
            manufacturerByUser.put(userId, id);
        }

        Set<UUID> admins = Set.copyOf(src.sql("""
                select ua.cecloudv2_user from user_authority ua join authority a on a.id = ua.authority
                where a.authority_code = 'ADMIN'""").query(UUID.class).list());
        // hashes are copied without being looked at
        for (var u : src.sql("select id, username, password, enabled from cecloudv2_user order by username")
                .query().listOfRows()) {
            UUID userId = (UUID) u.get("id");
            if (loginByLegacyId.containsKey(userId)) {
                report.add("login: already in v3");
                continue;
            }
            if (isDone(done, "USER", userId)) {
                report.add(manufacturerByUser.containsKey(userId) ? "login: already in v3" : "login: deleted in v3, left out");
                continue;
            }
            String username = text(u, "username").trim();
            boolean admin = admins.contains(userId);
            Long manufacturerId = admin ? null : manufacturerByUser.get(userId);
            if (logins.containsKey(username.toLowerCase())) {
                report.add("login: username taken, left out");
                report.issue("user", userId, "username already exists in v3 (e.g. the bootstrap administrator); not imported");
                continue;
            }
            if (!admin && manufacturerId == null && usersWithAccount.contains(userId)) {
                report.add("login: business left out");
                continue;
            }
            target.sql("""
                    insert into app_user (username, password_hash, role, manufacturer_id, enabled, legacy_id)
                    values (?,?,?,?,?,?)""")
                    .params(username, u.get("password"), admin ? "ADMIN" : "MANUFACTURER", manufacturerId,
                            !Boolean.FALSE.equals(u.get("enabled")), userId)
                    .update();
            remember("USER", userId);
            report.add("login: added");
            if (admin) {
                report.issue("user", userId, "added as an ADMINISTRATOR, as in v2");
            } else if (manufacturerId == null) {
                report.issue("user", userId, "login without a business profile (as in legacy)");
            }
        }
        return result;
    }

    private void defaults(JdbcClient src, Map<String, Set<String>> done, Map<Long, Long> manufacturers,
                          MigrationReport report) {
        Set<Long> present = new HashSet<>(target.sql("select manufacturer_id from declaration_defaults")
                .query(Long.class).list());
        for (var d : src.sql("select * from doc_configuration order by account").query().listOfRows()) {
            long account = number(d, "account");
            Long manufacturerId = manufacturers.get(account);
            if (manufacturerId == null || isDone(done, "DEFAULTS", account) || !present.add(manufacturerId)) {
                report.add(manufacturerId == null ? "declaration defaults: business left out"
                        : "declaration defaults: already in v3");
                continue;
            }
            target.sql("insert into declaration_defaults (manufacturer_id, signature_place, fields) values (?,?,?::jsonb)")
                    .params(manufacturerId, d.get("signature_location"), fieldsJson(d)).update();
            remember("DEFAULTS", account);
            report.add("declaration defaults: added");
        }
    }

    private Map<Long, ProductRow> products(JdbcClient src, Map<String, Set<String>> done, Map<Long, Long> manufacturers,
                                           MigrationReport report) {
        List<LegalAct> acts = legalActs.findAllByOrderBySortOrder();
        Map<Long, LegalAct> actByDirective = acts.stream().filter(a -> a.getLegacyDirectiveId() != null)
                .collect(Collectors.toMap(LegalAct::getLegacyDirectiveId, Function.identity()));
        Map<Short, LegalAct> actById = acts.stream().collect(Collectors.toMap(LegalAct::getId, Function.identity()));
        Map<Long, ProductRow> byLegacyId = new HashMap<>();
        Map<String, ProductRow> byName = new HashMap<>();
        target.sql("select id, manufacturer_id, name, legal_act_id, standards, additional_legislation, legacy_id from product")
                .query((rs, n) -> {
                    ProductRow p = new ProductRow();
                    p.id = rs.getLong(1);
                    p.manufacturerId = rs.getLong(2);
                    p.name = rs.getString(3);
                    p.act = actById.get(rs.getShort(4));
                    p.standards = rs.getString(5);
                    p.additional = rs.getString(6);
                    p.legacyId = rs.getObject(7, Long.class);
                    byName.put(p.manufacturerId + ":" + p.name, p);
                    if (p.legacyId != null) {
                        byLegacyId.put(p.legacyId, p);
                    }
                    return null;
                }).list();
        Map<Long, ProductRow> result = new HashMap<>();
        for (var m : src.sql("select id, account, name, directive, standard, additional_directives from machine order by id")
                .query().listOfRows()) {
            long legacyId = number(m, "id");
            ProductRow p = byLegacyId.get(legacyId);
            if (p != null) {
                report.add("product: already in v3");
                result.put(legacyId, p);
                continue;
            }
            if (isDone(done, "MACHINE", legacyId)) {
                report.add("product: deleted in v3, left out");
                continue;
            }
            Long manufacturerId = manufacturers.get(number(m, "account"));
            LegalAct act = actByDirective.get(number(m, "directive"));
            if (manufacturerId == null || act == null) {
                report.add(manufacturerId == null ? "product: business left out" : "product: unknown directive, left out");
                if (act == null) {
                    report.issue("machine", legacyId, "directive " + m.get("directive") + " is not known in v3; left out "
                            + "with its units and documents");
                }
                continue;
            }
            String name = text(m, "name");
            String standards = text(m, "standard");
            String additional = text(m, "additional_directives");
            ProductRow same = byName.get(manufacturerId + ":" + name);
            if (same != null && same.legacyId == null && same.act == act
                    && OldImporter.norm(same.standards).equals(OldImporter.norm(standards))
                    && OldImporter.norm(same.additional).equals(OldImporter.norm(additional))) {
                same.legacyId = legacyId;
                target.sql("update product set legacy_id = ? where id = ?").params(legacyId, same.id).update();
                report.add("product: already in v3");
                p = same;
            } else {
                p = new ProductRow();
                p.id = newId("product", legacyId);
                p.manufacturerId = manufacturerId;
                p.name = name;
                for (int i = 2; byName.containsKey(manufacturerId + ":" + p.name); i++) {
                    p.name = (name.length() > 245 ? name.substring(0, 245) : name) + " (" + i + ")";
                }
                if (same != null) {
                    report.issue("machine", legacyId, "v3 has another product with this name; added with a number after "
                            + "its name");
                }
                p.act = act;
                p.standards = standards;
                p.additional = additional;
                p.legacyId = legacyId;
                target.sql("""
                        insert into product (id, manufacturer_id, name, legal_act_id, standards,
                            additional_legislation, legacy_id)
                        overriding system value values (?,?,?,?,?,?,?)""")
                        .params(p.id, manufacturerId, p.name, act.getId(), standards, additional, legacyId).update();
                byName.put(manufacturerId + ":" + p.name, p);
                report.add("product: added");
            }
            remember("MACHINE", legacyId);
            result.put(legacyId, p);
        }
        return result;
    }

    private Map<Long, UnitRow> units(JdbcClient src, Map<String, Set<String>> done, Map<Long, ProductRow> products,
                                     MigrationReport report) {
        Map<Long, UnitRow> byLegacyId = new HashMap<>();
        Map<String, UnitRow> bySerial = new HashMap<>();
        target.sql("select u.id, product_id, serial_number, u.legacy_id, "
                + "exists (select 1 from declaration d where d.unit_id = u.id) from product_unit u").query((rs, n) -> {
            UnitRow u = new UnitRow();
            u.id = rs.getLong(1);
            u.productId = rs.getLong(2);
            u.serial = rs.getString(3);
            u.legacyId = rs.getObject(4, Long.class);
            u.declared = rs.getBoolean(5);
            bySerial.put(u.productId + ":" + u.serial, u);
            if (u.legacyId != null) {
                byLegacyId.put(u.legacyId, u);
            }
            return null;
        }).list();
        Map<Long, UnitRow> result = new HashMap<>();
        for (var s : src.sql("select id, machine, sn, type from serial_number order by id").query().listOfRows()) {
            long legacyId = number(s, "id");
            String serial = text(s, "sn");
            String type = text(s, "type");
            boolean placeholder = serial.equals(String.valueOf(legacyId));
            UnitRow u = byLegacyId.get(legacyId);
            if (u != null) {
                result.put(legacyId, u);
                if (!placeholder && u.placeholder() && !u.declared) {
                    if (bySerial.containsKey(u.productId + ":" + serial)) {
                        report.issue("unit", legacyId, "v2 gave it a serial number that another v3 unit of the product has; "
                                + "not changed");
                    } else {
                        bySerial.remove(u.productId + ":" + u.serial);
                        u.serial = serial;
                        bySerial.put(u.productId + ":" + serial, u);
                        target.sql("update product_unit set serial_number = ?, type_designation = ? where id = ?")
                                .params(serial, type, u.id).update();
                        report.add("unit: placeholder replaced by its serial number");
                        continue;
                    }
                }
                report.add("unit: already in v3");
                continue;
            }
            if (isDone(done, "UNIT", legacyId)) {
                report.add("unit: deleted in v3, left out");
                continue;
            }
            ProductRow p = products.get(number(s, "machine"));
            if (p == null) {
                report.add("unit: product left out");
                continue;
            }
            UnitRow same = placeholder ? null : bySerial.get(p.id + ":" + serial);
            if (same != null && same.legacyId != null) {
                report.add("unit: serial number taken, left out");
                report.issue("unit", legacyId, "another unit of the product has its serial number in v3; left out");
                continue;
            }
            if (same != null) {
                u = same;
                u.legacyId = legacyId;
                target.sql("update product_unit set legacy_id = ? where id = ?").params(legacyId, u.id).update();
                report.add("unit: already in v3");
            } else {
                u = new UnitRow();
                u.id = newId("product_unit", legacyId);
                u.productId = p.id;
                u.legacyId = legacyId;
                // a placeholder is the unit's own id, whichever it got
                u.serial = placeholder ? String.valueOf(u.id) : serial;
                target.sql("""
                        insert into product_unit (id, product_id, serial_number, type_designation, legacy_id)
                        overriding system value values (?,?,?,?,?)""")
                        .params(u.id, p.id, u.serial, placeholder && serial.equals(type) ? u.serial : type, legacyId)
                        .update();
                bySerial.put(p.id + ":" + u.serial, u);
                report.add("unit: added");
            }
            remember("UNIT", legacyId);
            result.put(legacyId, u);
        }
        return result;
    }

    // declarations (v2 doc): the template version in force on the issue date
    private void declarations(JdbcClient src, Map<String, Set<String>> done, Map<Long, ProductRow> products,
                              Map<Long, UnitRow> units, MigrationReport report) {
        Map<Long, LegalAct> actByProduct = new HashMap<>();
        products.values().forEach(p -> actByProduct.put(p.id, p.act));
        for (var d : src.sql("select doc.*, s.sn from doc join serial_number s on s.id = doc.serial_number order by doc.id")
                .query().listOfRows()) {
            long legacyId = number(d, "id");
            long legacyUnit = number(d, "serial_number");
            UnitRow unit = units.get(legacyUnit);
            if (isDone(done, "DOC", legacyId)) {
                report.add(unit != null && unit.declared ? "declaration: already in v3" : "declaration: deleted in v3, left out");
                continue;
            }
            if (unit == null) {
                report.add("declaration: unit left out");
                continue;
            }
            if (unit.declared) {
                report.add("declaration: unit already has one in v3");
                continue;
            }
            String serial = text(d, "sn");
            if (!serial.equals(unit.serial) && !(serial.equals(String.valueOf(legacyUnit)) && unit.placeholder())) {
                report.add("declaration: serial number differs, left out");
                report.issue("declaration", legacyId, "its unit " + legacyUnit + " has another serial number in v3; left out");
                continue;
            }
            LocalDate issue = ((Date) d.get("issuance_date")).toLocalDate();
            LegalAct act = actByProduct.get(unit.productId);
            DeclarationTemplate template;
            try {
                template = rules.templateInForce(act, issue);
            } catch (gr.cecloud.common.Errors.BusinessRuleException e) {
                report.add("declaration: not valid on its date, left out");
                report.issue("declaration", legacyId, "no template of " + act.getCode() + " in force on " + issue
                        + "; not imported");
                continue;
            }
            target.sql("""
                    insert into declaration (id, unit_id, template_id, issue_date, production_date, signatory_name,
                        signature_place, beneficiary_name, fields, legacy_id)
                    overriding system value values (?,?,?,?,?,?,?,?,?::jsonb,?)""")
                    .params(newId("declaration", legacyId), unit.id, template.getId(), Date.valueOf(issue),
                            d.get("production_date"), d.get("production_manager"), d.get("signature_location"),
                            d.get("beneficiary_name"), fieldsJson(d), legacyId)
                    .update();
            unit.declared = true;
            remember("DOC", legacyId);
            report.add("declaration: added");
        }
    }

    // technical-file documents (v2 machine_file); the files themselves follow in the file step
    private void documents(JdbcClient src, Map<String, Set<String>> done, Map<Long, ProductRow> products,
                           MigrationReport report) {
        Map<String, Long> categoryByCode = rules.currentCategories().stream()
                .collect(Collectors.toMap(c -> c.getCode(), c -> c.getId()));
        Set<Long> live = new HashSet<>();
        Map<String, Long> unlinked = new HashMap<>(); // product, category and size -> document not from v2
        target.sql("select id, product_id, category_id, size_bytes, legacy_id from technical_document").query((rs, n) -> {
            Long legacyId = rs.getObject(5, Long.class);
            if (legacyId != null) {
                live.add(legacyId);
            } else {
                unlinked.put(rs.getLong(2) + ":" + rs.getLong(3) + ":" + rs.getLong(4), rs.getLong(1));
            }
            return null;
        }).list();
        for (var f : src.sql("""
                select f.id, f.machine, f.original_file_name, f.url, f.content_type, f.size, st.code
                from machine_file f join machine_file_subtype st on st.id = f.sub_type order by f.id""")
                .query().listOfRows()) {
            long legacyId = number(f, "id");
            if (live.contains(legacyId) || isDone(done, "FILE", legacyId)) {
                report.add(live.contains(legacyId) ? "document: already in v3" : "document: deleted in v3, left out");
                continue;
            }
            ProductRow p = products.get(number(f, "machine"));
            Long category = categoryByCode.get(text(f, "code"));
            if (p == null || category == null) {
                report.add(p == null ? "document: product left out" : "document: unknown category, left out");
                if (category == null) {
                    report.issue("document", legacyId, "category " + f.get("code") + " is not known in v3; left out");
                }
                continue;
            }
            // same product, category and exact size: the same file, e.g. from the oldest version
            Long same = unlinked.remove(p.id + ":" + category + ":" + number(f, "size"));
            if (same != null) {
                target.sql("update technical_document set legacy_id = ? where id = ?").params(legacyId, same).update();
                report.add("document: already in v3");
            } else {
                target.sql("""
                        insert into technical_document (id, product_id, category_id, original_filename, content_type,
                            size_bytes, storage_key, legacy_id, legacy_url)
                        overriding system value values (?,?,?,?,?,?,?,?,?)""")
                        .params(newId("technical_document", legacyId), p.id, category, f.get("original_file_name"),
                                f.get("content_type"), f.get("size"), documentKey(p.manufacturerId, p.id, legacyId),
                                legacyId, f.get("url"))
                        .update();
                report.add("document: added");
            }
            remember("FILE", legacyId);
        }
    }

    private String fieldsJson(Map<String, Object> row) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (String col : FIELD_COLUMNS) {
            if (row.get(col) != null) {
                fields.put(camel(col), text(row, col));
            }
        }
        return json.write(fields);
    }

    static String camel(String snake) {
        StringBuilder s = new StringBuilder();
        boolean up = false;
        for (char c : snake.toCharArray()) {
            if (c == '_') {
                up = true;
            } else {
                s.append(up ? Character.toUpperCase(c) : c);
                up = false;
            }
        }
        return s.toString();
    }

    static String documentKey(long manufacturerId, long productId, long legacyFileId) {
        return "manufacturers/" + manufacturerId + "/products/" + productId + "/legacy-" + legacyFileId;
    }

    // ------------------------------------------------------------------------------------------ counts

    private void reconcile(JdbcClient src, MigrationReport report) {
        count(report, "manufacturer (account)", src, "select count(*) from account",
                "select count(*) from manufacturer where legacy_id is not null");
        count(report, "declaration defaults (doc_configuration)", src, "select count(*) from doc_configuration",
                "select count(*) from declaration_defaults d join manufacturer m on m.id = d.manufacturer_id "
                        + "where m.legacy_id is not null");
        count(report, "login (cecloudv2_user)", src, "select count(*) from cecloudv2_user",
                "select count(*) from app_user where legacy_id is not null");
        count(report, "product (machine)", src, "select count(*) from machine",
                "select count(*) from product where legacy_id is not null");
        count(report, "unit (serial_number)", src, "select count(*) from serial_number",
                "select count(*) from product_unit where legacy_id is not null");
        count(report, "declaration (doc)", src, "select count(*) from doc",
                "select count(*) from declaration where legacy_id is not null");
        count(report, "technical document (machine_file)", src, "select count(*) from machine_file",
                "select count(*) from technical_document where legacy_id is not null");
        count(report, "logo (account.logo)", src, "select count(*) from account where coalesce(logo, '') <> ''",
                "select count(*) from manufacturer where legacy_id is not null and logo_key is not null");
        count(report, "signature (account.signature)", src,
                "select count(*) from account where coalesce(signature, '') <> ''",
                "select count(*) from manufacturer where legacy_id is not null and signature_key is not null");
    }

    private void count(MigrationReport report, String name, JdbcClient src, String sourceSql, String targetSql) {
        report.counts.put(name, new MigrationReport.Count(src.sql(sourceSql).query(Long.class).single(),
                target.sql(targetSql).query(Long.class).single()));
    }

    // ------------------------------------------------------------------------------------------ files

    private void copyFiles(JdbcClient src, MigrationReport report) {
        Map<Long, String> legacyKeys = new HashMap<>();
        src.sql("select id, s3_key from machine_file").query((rs, n) ->
                legacyKeys.put(rs.getLong("id"), rs.getString("s3_key"))).list();
        List<DocFile> docs = target.sql("""
                select legacy_id, product_id, storage_key, content_type, size_bytes from technical_document
                where legacy_id is not null order by legacy_id""")
                .query((rs, n) -> new DocFile(rs.getLong(1), rs.getLong(2), rs.getString(3),
                        legacyKeys.get(rs.getLong(1)), rs.getString(4), rs.getLong(5)))
                .list();
        try (LegacyBucket legacy = new LegacyBucket(props.legacyS3())) {
            int i = 0;
            for (DocFile d : docs) {
                if (++i % 25 == 0) {
                    log.info("documents: {}/{}", i, docs.size());
                }
                if (storage.exists(d.key())) {
                    report.file("document: already copied");
                    continue;
                }
                Optional<byte[]> bytes = d.legacyKey() == null ? Optional.empty() : legacy.read(d.legacyKey());
                if (bytes.isEmpty()) {
                    report.file("document: missing in legacy bucket");
                    report.issue("document", d.id(), "file not found in the legacy bucket; listed without content");
                    continue;
                }
                byte[] b = bytes.get();
                storage.put(d.key(), new ByteArrayInputStream(b), b.length, d.contentType());
                if (b.length != d.size()) {
                    target.sql("update technical_document set size_bytes = ? where legacy_id = ?")
                            .params(b.length, d.id()).update();
                    report.issue("document", d.id(), "stored size " + d.size() + " differs from the file ("
                            + b.length + "); corrected");
                }
                report.file("document: copied");
            }
            copyImages(src, legacy, report);
        }
    }

    private void copyImages(JdbcClient src, LegacyBucket legacy, MigrationReport report) {
        record Img(long account, String logo, String signature) {
        }
        List<Img> images = src.sql("select id, logo, signature from account order by id")
                .query((rs, n) -> new Img(rs.getLong(1), rs.getString(2), rs.getString(3))).list();
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15))
                .followRedirects(HttpClient.Redirect.NORMAL).build();
        Map<Long, Long> manufacturerByAccount = new HashMap<>();
        target.sql("select legacy_id, id from manufacturer where legacy_id is not null").query((rs, n) ->
                manufacturerByAccount.put(rs.getLong(1), rs.getLong(2))).list();
        Set<String> done = Set.copyOf(target.sql("""
                select entity || legacy_id from legacy_import where entity in ('LOGO', 'SIGNATURE')""")
                .query(String.class).list());
        for (Img img : images) {
            Long manufacturerId = manufacturerByAccount.get(img.account());
            if (manufacturerId == null) {
                continue;
            }
            for (String kind : List.of("logo", "signature")) {
                if (done.contains(kind.toUpperCase() + img.account())) {
                    report.file(kind + ": already copied");
                } else {
                    copyImage(img.account(), manufacturerId, kind, kind.equals("logo") ? img.logo() : img.signature(),
                            legacy, http, report);
                }
            }
        }
    }

    private void copyImage(long account, long manufacturerId, String kind, String url, LegacyBucket legacy,
                           HttpClient http, MigrationReport report) {
        if (url == null || url.isBlank()) {
            return;
        }
        String column = kind + "_key";
        String current = target.sql("select " + column + " from manufacturer where id = ?").param(manufacturerId)
                .query(String.class).optional().orElse(null);
        if (current != null) {
            report.file(kind + ": v3 has its own");
            return;
        }
        URI uri;
        try {
            uri = URI.create(url.trim().replace(" ", "%20"));
        } catch (IllegalArgumentException e) {
            report.file(kind + ": invalid address");
            report.issue(kind, account, "invalid address; left out");
            return;
        }
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase();
        Optional<byte[]> bytes;
        String source;
        if (host.startsWith(legacy.bucket() + ".") && host.endsWith("digitaloceanspaces.com")) {
            String key = URLDecoder.decode(uri.getRawPath().substring(1), StandardCharsets.UTF_8);
            bytes = legacy.read(key);
            source = "legacy bucket";
        } else if (props.fetchExternalImages() && ("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()))) {
            bytes = download(http, uri);
            source = "external host " + host;
        } else {
            report.file(kind + ": external, not fetched");
            report.issue(kind, account, "hosted on " + host + "; not fetched");
            return;
        }
        if (bytes.isEmpty()) {
            report.file(kind + ": not found");
            report.issue(kind, account, "not found at " + source + "; left out");
            return;
        }
        byte[] b = bytes.get();
        String type = imageType(b);
        if (type == null && isWebp(b)) {
            // Legacy rendered PDFs in Chromium, which shows WebP; the v3 PDF renderer takes PNG/JPEG only.
            b = webpToPng(b);
            type = b == null ? null : "image/png";
            if (type != null) {
                report.issue(kind, account, "WebP image converted to PNG");
            }
        }
        if (type == null) {
            report.file(kind + ": not PNG/JPEG");
            report.issue(kind, account, "from " + source + " is not a PNG or JPEG image; left out");
            return;
        }
        String key = "manufacturers/" + manufacturerId + "/" + kind + "-legacy";
        storage.put(key, new ByteArrayInputStream(b), b.length, type);
        target.sql("update manufacturer set " + column + " = ?, " + kind + "_content_type = ? where id = ?")
                .params(key, type, manufacturerId).update();
        remember(kind.toUpperCase(), account);
        report.file(kind + ": copied from " + (source.startsWith("legacy") ? "legacy bucket" : "external host"));
    }

    private Optional<byte[]> download(HttpClient http, URI uri) {
        try {
            HttpResponse<InputStream> r = http.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30))
                    .header("User-Agent", "cecloud-migration").GET().build(), HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream in = r.body()) {
                if (r.statusCode() != 200) {
                    return Optional.empty();
                }
                byte[] b = in.readNBytes(MAX_IMAGE_BYTES + 1);
                return b.length > MAX_IMAGE_BYTES ? Optional.empty() : Optional.of(b);
            }
        } catch (IOException e) {
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    static boolean isWebp(byte[] b) {
        return b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
    }

    static byte[] webpToPng(byte[] webp) {
        try {
            java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(new ByteArrayInputStream(webp));
            if (img == null) {
                return null;
            }
            var out = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    static String imageType(byte[] b) {
        if (b.length >= 8 && (b[0] & 0xff) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return "image/png";
        }
        if (b.length >= 3 && (b[0] & 0xff) == 0xFF && (b[1] & 0xff) == 0xD8 && (b[2] & 0xff) == 0xFF) {
            return "image/jpeg";
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------ report

    private void writeReport(MigrationReport report) {
        try {
            Path dir = Path.of(props.reportDir() == null ? "migration-reports" : props.reportDir());
            Files.createDirectories(dir);
            String stamp = report.startedAt.toString().replace(":", "").replace(".", "");
            Files.writeString(dir.resolve("migration-" + stamp + ".md"), report.markdown());
            Files.writeString(dir.resolve("migration-" + stamp + ".json"), json.write(Map.of(
                    "startedAt", report.startedAt.toString(), "finishedAt", String.valueOf(report.finishedAt),
                    "dryRun", report.dryRun, "rows", report.rows, "counts", report.counts, "files", report.files,
                    "issues", report.issues)));
            log.info("migration report written to {}", dir.toAbsolutePath());
            log.info("\n{}", report.markdown());
        } catch (IOException e) {
            log.error("could not write the migration report", e);
        }
    }
}
