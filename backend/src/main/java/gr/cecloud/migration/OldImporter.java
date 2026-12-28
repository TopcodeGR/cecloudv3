package gr.cecloud.migration;

import gr.cecloud.common.Json;
import gr.cecloud.config.AppProperties;
import gr.cecloud.legalact.LegalAct;
import gr.cecloud.legalact.LegalActRepository;
import gr.cecloud.rules.DeclarationTemplate;
import gr.cecloud.rules.DeclarationTemplateRepository;
import gr.cecloud.rules.RuleService;
import gr.cecloud.storage.BlobStorage;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Brings over what is missing from the oldest CE Cloud (Node, now on PostgreSQL), and can be run again whenever that
 * application has new data.
 * <ol>
 * <li>Database step, in one transaction: manufacturers, products (old "machines"), units and declarations
 * (old "variableFiles"). Table {@code old_import} remembers every old record already handled; records that are
 * in v3 for another reason (they came through v2) are recognised and linked. Rows that exist in v3 are not
 * changed, except that a login without a business gets the business of the same username.</li>
 * <li>File step, after the commit, one short transaction per file: an interrupted or partly failed run is
 * completed by the next one.</li>
 * </ol>
 * The old database and bucket are only read.
 */
@Component
public class OldImporter {

    private static final Logger log = LoggerFactory.getLogger(OldImporter.class);
    private static final ZoneId ATHENS = ZoneId.of("Europe/Athens");
    private static final String DRIVE = "legacy/drive/";
    private static final int CHUNK = 1000;
    private static final int COPY_THREADS = 8;
    /** Old file group and list → v3 document category. */
    private static final Map<String, String> CATEGORIES = Map.ofEntries(
            Map.entry("fixedFiles.safetyList", "GENERAL_DESCRIPTION"),
            Map.entry("fixedFiles.safetyMatrix", "SAFETY_REQUIREMENTS_TABLE"),
            Map.entry("fixedFiles.riskAssessmentStudy", "RISK_ASSESSMENT_STUDY"),
            Map.entry("fixedFiles.calculationsFile", "CALCULATIONS_MANUAL"),
            Map.entry("fixedFiles.testsFile", "TRIALS_MANUAL"),
            Map.entry("fixedFiles.regulationsFile", "REGULATIONS_LIST"),
            Map.entry("fixedFiles.manuals", "USAGE_MANUALS"),
            Map.entry("fixedFiles.qualityControl", "QUALITY_CONTROL_PLAN"),
            Map.entry("manualFiles.designs", "DESIGNS"),
            Map.entry("manualFiles.partsDeclarationsOfCompliance", "COMPONENTS_DECLARATION_OF_COMPLIANCE"),
            Map.entry("manualFiles.photos", "PHOTOS"));
    /** Links of an even older file server: same folders, moved to the bucket for some machines. */
    private static final Pattern FILES_PATH = Pattern.compile("/files/([0-9a-f]{24}/machines/[0-9a-f]{24}/.+)$");

    private static final class ProductRow {
        Long id;
        long manufacturerId;
        String name;
        short actId;
        String standards;
        String additional;
        final Map<String, UnitRow> units = new HashMap<>();
        final Set<String> documents = new HashSet<>(); // category id + ":" + size
    }

    private static final class UnitRow {
        Long id;
        String serial;
        String oldId;
        boolean declared;
    }

    private record NewDeclaration(UnitRow unit, String oldId, long templateId, LocalDate issued, LocalDate produced,
                                  String signatory) {
    }

    private record Link(String entity, String oldId, long targetId, boolean created) {
    }

    private record DocumentJob(String oldId, ProductRow product, long categoryId, String key, String url) {
    }

    private record ImageJob(String oldId, long manufacturerId, String kind, String url) {
    }

    /** State of one run. */
    private final class Run {
        final OldImportReport report;
        final Map<String, Map<String, Long>> done = new HashMap<>();
        final List<Link> links = new ArrayList<>();
        final List<DocumentJob> documents = new ArrayList<>();
        final List<ImageJob> images = new ArrayList<>();
        final Map<String, Long> objects;
        final Map<String, String> keyByNfc = new HashMap<>();

        Run(OldImportReport report, Map<String, Long> objects) {
            this.report = report;
            this.objects = objects;
            objects.keySet().forEach(k -> keyByNfc.put(nfc(k), k));
        }

        Long done(String entity, String oldId) {
            return done.getOrDefault(entity, Map.of()).get(oldId);
        }
    }

    private final OldMigrationProperties props;
    private final AppProperties app;
    private final JdbcClient db;
    private final TransactionTemplate tx;
    private final LegalActRepository legalActs;
    private final DeclarationTemplateRepository templates;
    private final RuleService rules;
    private final PasswordEncoder encoder;
    private final BlobStorage storage;
    private final Json json;

    public OldImporter(OldMigrationProperties props, AppProperties app, JdbcClient db, TransactionTemplate tx,
                       LegalActRepository legalActs, DeclarationTemplateRepository templates, RuleService rules,
                       PasswordEncoder encoder, BlobStorage storage, Json json) {
        this.props = props;
        this.app = app;
        this.db = db;
        this.tx = tx;
        this.legalActs = legalActs;
        this.templates = templates;
        this.rules = rules;
        this.encoder = encoder;
        this.storage = storage;
        this.json = json;
    }

    /** Runs against the configured old database and bucket (profile migration-old). */
    public OldImportReport run() {
        return run(props.dryRun());
    }

    /** The same, with the choice between check and import made by the caller (admin app). */
    public OldImportReport run(boolean dryRun) {
        try (LegacyBucket bucket = new LegacyBucket(props.legacyS3())) {
            return run(() -> OldSource.postgres(props.sourceUrl(), props.sourceUsername(),
                            props.sourcePassword()), bucket, props.links(), dryRun,
                    props.copyFiles(), props.maxFiles());
        }
    }

    public OldImportReport run(java.util.function.Supplier<OldSource> connect, OldFiles files,
                               Map<String, Long> accountLinks, boolean dryRun, boolean copyFiles, int maxFiles) {
        OldImportReport report = new OldImportReport(dryRun);
        try {
            guardTargetBucket();
            OldSource source = connect.get();
            log.info("old database: {} users, {} machines", source.users().size(), source.machines().size());
            Run run = new Run(report, files.list(DRIVE));
            log.info("old bucket: {} objects under {}", run.objects.size(), DRIVE);
            tx.executeWithoutResult(status -> {
                importDatabase(source, accountLinks, run);
                if (dryRun) {
                    status.setRollbackOnly();
                }
            });
            log.info("database step done{}", dryRun ? " and rolled back (dry run)" : "");
            if (dryRun || !copyFiles) {
                report.add("document: still to copy", run.documents.size());
                report.add("logo/signature: still to copy", run.images.size());
            } else {
                copyFiles(run, files, maxFiles);
            }
        } catch (RuntimeException e) {
            log.error("import failed; a database step in progress was rolled back", e);
            report.issue("import", "-", "FAILED: " + e.getClass().getSimpleName());
            report.failed = true;
        } finally {
            writeReport(report);
        }
        return report;
    }

    /** The old bucket is a read-only source: never accept it as the v3 target. */
    private void guardTargetBucket() {
        var st = app.storage();
        if ("s3".equals(st.type())) {
            String target = st.s3() == null ? null : st.s3().bucket();
            if (target == null || target.isBlank() || target.equalsIgnoreCase(props.legacyS3().bucket())) {
                throw new IllegalStateException("target bucket must be set and differ from the legacy bucket");
            }
        }
    }

    // ------------------------------------------------------------------------------------------ database

    private void importDatabase(OldSource source, Map<String, Long> accountLinks, Run run) {
        if (!db.sql("select pg_try_advisory_xact_lock(?)").param(LegacyImporter.LOCK).query(Boolean.class).single()) {
            throw new IllegalStateException("another import is running");
        }
        db.sql("select entity, old_id, target_id from old_import").query((rs, n) ->
                run.done.computeIfAbsent(rs.getString(1), e -> new HashMap<>())
                        .put(rs.getString(2), rs.getLong(3))).list();
        Map<String, Long> manufacturerByUser = manufacturers(source.users(), accountLinks, run);
        Map<String, ProductRow> productByMachine = products(source.machines(), manufacturerByUser, run);
        units(source.machines(), productByMachine, run);
        documents(source.machines(), productByMachine, run);
        insert("old_import (entity, old_id, target_id, created)",
                "entity varchar, old_id varchar, target_id bigint, created boolean",
                "entity, old_id, target_id, created", run.links.stream().map(l -> row("entity", l.entity(),
                        "old_id", l.oldId(), "target_id", l.targetId(), "created", l.created())).toList());
    }

    private Map<String, Long> manufacturers(List<Document> users, Map<String, Long> accountLinks, Run run) {
        record Existing(long id, String name, String vat, String phone) {
        }
        List<Existing> all = db.sql("select id, business_name, vat_number, phone from manufacturer")
                .query((rs, n) -> new Existing(rs.getLong(1), norm(rs.getString(2)), digits(rs.getString(3)),
                        digits(rs.getString(4)))).list();
        Map<Long, Existing> byId = all.stream().collect(Collectors.toMap(Existing::id, Function.identity()));
        Map<String, Long> manufacturerByLogin = new HashMap<>();
        Set<String> loginsWithoutBusiness = new HashSet<>();
        Set<String> administrators = new HashSet<>();
        db.sql("select lower(username), manufacturer_id, role from app_user").query((rs, n) -> {
            Long id = rs.getObject(2, Long.class);
            if (id != null) {
                manufacturerByLogin.put(rs.getString(1), id);
            } else {
                ("ADMIN".equals(rs.getString(3)) ? administrators : loginsWithoutBusiness).add(rs.getString(1));
            }
            return null;
        }).list();
        Set<Long> withoutLogo = Set.copyOf(db.sql("""
                select m.id from manufacturer m join old_import o on o.entity = 'MANUFACTURER' and o.target_id = m.id
                where o.created and m.logo_key is null""").query(Long.class).list());
        Set<Long> withoutSignature = Set.copyOf(db.sql("""
                select m.id from manufacturer m join old_import o on o.entity = 'MANUFACTURER' and o.target_id = m.id
                where o.created and m.signature_key is null""").query(Long.class).list());

        Map<String, Long> result = new HashMap<>();
        for (Document u : users) {
            String oldId = id(u);
            Long done = run.done("MANUFACTURER", oldId);
            if (done != null) {
                if (!byId.containsKey(done)) {
                    run.report.add("manufacturer: deleted in v3, left out");
                    continue;
                }
                run.report.add("manufacturer: already in v3");
                result.put(oldId, done);
                if (withoutLogo.contains(done)) {
                    image(run, oldId, done, "logo", u.getString("logo"));
                }
                if (withoutSignature.contains(done)) {
                    image(run, oldId, done, "signature", u.getString("signature"));
                }
                continue;
            }
            String username = text(u, "username");
            String login = username.toLowerCase();
            String name = norm(text(u, "bussinesName"));
            Long match = accountLinks.get(oldId);
            if (match != null && !byId.containsKey(match)) {
                throw new IllegalStateException("OLD_ACCOUNT_LINKS: no manufacturer " + match);
            }
            if (match == null && manufacturerByLogin.containsKey(login)) {
                match = manufacturerByLogin.get(login);
                if (!similar(name, byId.get(match).name())) {
                    run.report.add("manufacturer: unclear, left out");
                    run.report.issue("user", oldId, "manufacturer " + match + " has this username but a different business name; left out with "
                            + "its machines. If they are the same, run with OLD_ACCOUNT_LINKS=" + oldId + "=" + match);
                    continue;
                }
            }
            if (match == null && !name.isEmpty()) {
                // the login was renamed in v2: same business name and same VAT number or phone
                String vat = digits(text(u, "AFM"));
                String phone = digits(text(u, "phone"));
                List<Existing> same = all.stream().filter(m -> m.name().equals(name)
                        && (!vat.isEmpty() && vat.equals(m.vat()) || samePhone(phone, m.phone()))).toList();
                match = same.size() == 1 ? same.getFirst().id() : null;
            }
            if (match != null) {
                run.report.add("manufacturer: already in v3");
                run.links.add(new Link("MANUFACTURER", oldId, match, false));
                result.put(oldId, match);
                continue;
            }
            if (username.isEmpty() || administrators.contains(login) || Boolean.TRUE.equals(u.getBoolean("isAdmin"))) {
                run.report.add("manufacturer: unclear, left out");
                run.report.issue("user", oldId, "administrator or no username; left out");
                continue;
            }
            long created = db.sql("""
                    insert into manufacturer (public_id, business_name, vat_number, tax_office, country, street, phone)
                    values (?,?,?,?,'GR',?,?) returning id""")
                    .params(UUID.randomUUID(), cut(text(u, "bussinesName").isEmpty() ? username
                                    : text(u, "bussinesName"), 255), cut(text(u, "AFM"), 255), cut(text(u, "DOI"), 255),
                            cut(text(u, "address"), 255), cut(text(u, "phone"), 255))
                    .query(Long.class).single();
            if (loginsWithoutBusiness.remove(login)) {
                db.sql("update app_user set manufacturer_id = ? where lower(username) = ? and manufacturer_id is null")
                        .params(created, login).update();
                run.report.issue("user", oldId, "added as manufacturer " + created + " to its existing v3 login");
            } else {
                // nobody knows this password: the administrator sets the first one
                db.sql("insert into app_user (username, password_hash, role, manufacturer_id) values (?,?,'MANUFACTURER',?)")
                        .params(cut(username, 250), encoder.encode(UUID.randomUUID().toString()), created).update();
                run.report.issue("user", oldId, "added as manufacturer " + created + "; set a password for its login");
            }
            run.report.add("manufacturer: added");
            run.links.add(new Link("MANUFACTURER", oldId, created, true));
            result.put(oldId, created);
            image(run, oldId, created, "logo", u.getString("logo"));
            image(run, oldId, created, "signature", u.getString("signature"));
        }
        return result;
    }

    private void image(Run run, String oldId, long manufacturerId, String kind, String url) {
        if (url != null && !url.isBlank()) {
            run.images.add(new ImageJob(oldId, manufacturerId, kind, url));
        }
    }

    private Map<String, ProductRow> products(List<Document> machines, Map<String, Long> manufacturerByUser, Run run) {
        Map<String, LegalAct> acts = legalActs.findAllByOrderBySortOrder().stream()
                .collect(Collectors.toMap(LegalAct::getCode, Function.identity()));
        Map<Long, ProductRow> byId = new HashMap<>();
        Map<String, List<ProductRow>> byName = new HashMap<>();
        Set<String> exactNames = new HashSet<>();
        db.sql("select id, manufacturer_id, name, legal_act_id, standards, additional_legislation from product order by id")
                .query((rs, n) -> {
                    ProductRow p = new ProductRow();
                    p.id = rs.getLong(1);
                    p.manufacturerId = rs.getLong(2);
                    p.name = rs.getString(3);
                    p.actId = rs.getShort(4);
                    p.standards = rs.getString(5);
                    p.additional = rs.getString(6);
                    byId.put(p.id, p);
                    byName.computeIfAbsent(p.manufacturerId + ":" + norm(p.name), k -> new ArrayList<>()).add(p);
                    exactNames.add(p.manufacturerId + ":" + p.name);
                    return null;
                }).list();
        db.sql("select product_id, u.id, serial_number, exists (select 1 from declaration d where d.unit_id = u.id) "
                + "from product_unit u").query((rs, n) -> {
            UnitRow u = new UnitRow();
            u.id = rs.getLong(2);
            u.serial = rs.getString(3);
            u.declared = rs.getBoolean(4);
            byId.get(rs.getLong(1)).units.put(u.serial, u);
            return null;
        }).list();
        db.sql("select product_id, category_id, size_bytes from technical_document").query((rs, n) ->
                byId.get(rs.getLong(1)).documents.add(rs.getLong(2) + ":" + rs.getLong(3))).list();

        Map<String, ProductRow> result = new HashMap<>();
        List<ProductRow> added = new ArrayList<>();
        Map<String, ProductRow> newLinks = new LinkedHashMap<>();
        for (Document m : machines) {
            String oldId = id(m);
            Long manufacturer = manufacturerByUser.get(text(m, "userID"));
            if (manufacturer == null) {
                run.report.add("product: owner not in v3, left out");
                run.report.issue("machine", oldId, "its user was deleted in the old application, or is left out above");
                continue;
            }
            OldDirective directive = OldDirective.parse(m.getString("directive"));
            Long done = run.done("PRODUCT", oldId);
            if (done != null) {
                ProductRow p = byId.get(done);
                if (p == null) {
                    run.report.add("product: deleted in v3, left out");
                } else {
                    run.report.add("product: already in v3");
                    result.put(oldId, p);
                }
                continue;
            }
            LegalAct act = directive.actCode() == null ? null : acts.get(directive.actCode());
            String name = cut((text(m, "name") + " " + text(m, "type")).strip(), 240);
            if (act == null || name.isEmpty()) {
                run.report.add("product: no matching legal act, left out");
                run.report.issue("machine", oldId, name.isEmpty() ? "has no name; left out"
                        : "directive \"" + m.getString("directive") + "\" has no declaration in v3; left out with its "
                        + list(m, "variableFiles").size() + " units");
                continue;
            }
            String standards = text(m, "standard");
            List<ProductRow> sameName = byName.computeIfAbsent(manufacturer + ":" + norm(name), k -> new ArrayList<>());
            // Declarations print the product's act and standards, so units join an existing product only when
            // those are the same; a machine without units has nothing to misprint.
            boolean noUnits = list(m, "variableFiles").isEmpty();
            ProductRow p = sameName.stream().filter(x -> x.actId == act.getId() && norm(x.standards).equals(norm(standards))
                    && norm(x.additional).equals(norm(directive.additional()))).findFirst()
                    .orElse(noUnits && !sameName.isEmpty() ? sameName.getFirst() : null);
            if (p == null) {
                p = new ProductRow();
                p.manufacturerId = manufacturer;
                p.name = name;
                for (int i = 2; exactNames.contains(manufacturer + ":" + p.name); i++) {
                    p.name = name + " (" + i + ")";
                }
                if (!sameName.isEmpty()) {
                    run.report.issue("machine", oldId, "v3 has a product with this name but another legal act or other "
                            + "standards; added separately" + (p.name.equals(name) ? "" : " with a number after its name"));
                }
                p.actId = act.getId();
                p.standards = cut(standards, 2000);
                p.additional = cut(directive.additional(), 1000);
                exactNames.add(manufacturer + ":" + p.name);
                sameName.add(p);
                added.add(p);
                run.report.add("product: added");
            } else {
                run.report.add("product: already in v3");
            }
            newLinks.put(oldId, p);
            result.put(oldId, p);
        }
        Map<String, ProductRow> pending = new HashMap<>();
        added.forEach(p -> pending.put(p.manufacturerId + ":" + p.name, p));
        insertReturning("product (manufacturer_id, name, legal_act_id, standards, additional_legislation)",
                "manufacturer_id bigint, name varchar, legal_act_id smallint, standards varchar, additional_legislation varchar",
                "manufacturer_id, name, legal_act_id, standards, additional_legislation", "manufacturer_id, name",
                added.stream().map(p -> row("manufacturer_id", p.manufacturerId, "name", p.name, "legal_act_id", p.actId,
                        "standards", p.standards, "additional_legislation", p.additional)).toList(),
                (id, key) -> pending.get(key).id = id);
        Set<ProductRow> fresh = new HashSet<>(added);
        // several old machines may share a new product: the first one created it
        newLinks.forEach((oldId, p) -> run.links.add(new Link("PRODUCT", oldId, p.id, fresh.remove(p))));
        return result;
    }

    private void units(List<Document> machines, Map<String, ProductRow> productByMachine, Run run) {
        Map<Short, List<DeclarationTemplate>> templatesByAct = new HashMap<>();
        Map<Long, UnitRow> byId = new HashMap<>();
        productByMachine.values().forEach(p -> p.units.values().forEach(u -> byId.put(u.id, u)));
        run.done.getOrDefault("UNIT", Map.of()).forEach((oldId, target) -> {
            if (byId.containsKey(target)) {
                byId.get(target).oldId = oldId;
            }
        });
        record NewUnit(ProductRow product, UnitRow unit) {
        }
        List<NewUnit> added = new ArrayList<>();
        Map<UnitRow, Boolean> newLinks = new LinkedHashMap<>();
        List<NewDeclaration> declarations = new ArrayList<>();
        for (Document m : machines) {
            ProductRow product = productByMachine.get(id(m));
            if (product == null) {
                continue;
            }
            int blank = 0;
            int duplicate = 0;
            boolean addedHere = false;
            // of several entries with one serial number, the completed and most recent declaration wins
            List<Document> entries = new ArrayList<>(list(m, "variableFiles"));
            entries.sort(Comparator.comparing((Document v) -> issued(v)).thenComparing(v -> !signatory(v).isEmpty())
                    .thenComparing(v -> date(v, "issueDate"), Comparator.nullsFirst(Comparator.naturalOrder()))
                    .reversed());
            for (Document v : entries) {
                String oldId = id(v);
                Long done = run.done("UNIT", oldId);
                UnitRow unit;
                if (done != null) {
                    unit = byId.get(done);
                    if (unit == null) {
                        run.report.add("unit: deleted in v3, left out");
                        continue;
                    }
                    run.report.add("unit: already in v3");
                } else {
                    String serial = cut(text(v, "serialNumber"), 255);
                    if (serial.isEmpty()) {
                        blank++;
                        continue;
                    }
                    unit = product.units.get(serial);
                    if (unit != null && unit.oldId != null) {
                        duplicate++;
                        continue;
                    }
                    boolean isNew = unit == null;
                    if (isNew) {
                        unit = new UnitRow();
                        unit.serial = serial;
                        product.units.put(serial, unit);
                        added.add(new NewUnit(product, unit));
                    }
                    addedHere |= isNew;
                    unit.oldId = oldId;
                    newLinks.put(unit, isNew);
                    run.report.add(isNew ? "unit: added" : "unit: already in v3");
                }
                if (!issued(v) || run.done("DECLARATION", oldId) != null) {
                    continue;
                }
                if (unit.declared) {
                    run.report.add("declaration: unit already has one in v3");
                    continue;
                }
                LocalDate issueDate = date(v, "issueDate");
                LocalDate produced = date(v, "productionDate");
                DeclarationTemplate template = issueDate == null ? null : template(templatesByAct.computeIfAbsent(
                        product.actId, templates::findByLegalActIdOrderByVersion), issueDate);
                if (template == null) {
                    run.report.add("declaration: not valid on its date, left out");
                    run.report.issue("unit", oldId, "its legal act has no declaration for issue date " + issueDate
                            + "; the unit has no declaration in v3");
                    continue;
                }
                unit.declared = true;
                declarations.add(new NewDeclaration(unit, oldId, template.getId(), issueDate,
                        produced == null ? issueDate : produced, cut(signatory(v), 255)));
            }
            if (addedHere && run.done("PRODUCT", id(m)) != null
                    && !norm(product.standards).equals(norm(text(m, "standard")))) {
                run.report.issue("machine", id(m), "new units were added, but its standards differ from product "
                        + product.id + "; their declarations print the v3 standards");
            }
            if (blank > 0) {
                run.report.add("unit: no serial number, left out", blank);
                run.report.issue("machine", id(m), blank + " unit(s) without a serial number; left out");
            }
            if (duplicate > 0) {
                run.report.add("unit: repeated serial number, left out", duplicate);
                run.report.issue("machine", id(m), duplicate + " unit(s) repeat a serial number of the same product; "
                        + "the most recent completed one is kept");
            }
        }
        Map<String, UnitRow> pending = new HashMap<>();
        added.forEach(a -> pending.put(a.product().id + ":" + a.unit().serial, a.unit()));
        insertReturning("product_unit (product_id, serial_number)", "product_id bigint, serial_number varchar",
                "product_id, serial_number", "product_id, serial_number", added.stream().map(a ->
                        row("product_id", a.product().id, "serial_number", a.unit().serial)).toList(),
                (id, key) -> pending.get(key).id = id);
        newLinks.forEach((u, isNew) -> run.links.add(new Link("UNIT", u.oldId, u.id, isNew)));

        Map<String, String> oldIdByUnit = new HashMap<>();
        declarations.forEach(d -> oldIdByUnit.put(String.valueOf(d.unit().id), d.oldId()));
        insertReturning("declaration (unit_id, template_id, issue_date, production_date, signatory_name, signature_place)",
                "unit_id bigint, template_id bigint, issue_date date, production_date date, signatory_name varchar",
                "unit_id, template_id, issue_date, production_date, signatory_name, ''", "unit_id",
                declarations.stream().map(d -> row("unit_id", d.unit().id, "template_id", d.templateId(),
                        "issue_date", d.issued().toString(), "production_date", d.produced().toString(),
                        "signatory_name", d.signatory())).toList(),
                (id, key) -> run.links.add(new Link("DECLARATION", oldIdByUnit.get(key), id, true)));
        run.report.add("declaration: added", declarations.size());
    }

    /**
     * The template in force on the date. v3 knows its templates from 2025 on; an older declaration is linked to
     * the first version of its act (the act itself was in force), one dated after the act's repeal to none.
     */
    private static DeclarationTemplate template(List<DeclarationTemplate> versions, LocalDate date) {
        return versions.stream().filter(t -> t.inForceOn(date)).findFirst().orElseGet(() ->
                !versions.isEmpty() && date.isBefore(versions.getFirst().getValidFrom()) ? versions.getFirst() : null);
    }

    /** The old application created an empty declaration with every unit; it counts once signed or printed. */
    private static boolean issued(Document unit) {
        Document d = unit.get("declarationOfCompliance", Document.class);
        return d != null && (!text(d, "fileCode").isEmpty() || !signatory(unit).isEmpty());
    }

    private static String signatory(Document unit) {
        Document data = data(unit);
        return data == null ? "" : text(data, "productionManager");
    }

    private static LocalDate date(Document unit, String field) {
        Document data = data(unit);
        Date d = data == null ? null : data.getDate(field);
        return d == null ? null : d.toInstant().atZone(ATHENS).toLocalDate();
    }

    private static Document data(Document unit) {
        Document d = unit.get("declarationOfCompliance", Document.class);
        return d == null ? null : d.get("data", Document.class);
    }

    private void documents(List<Document> machines, Map<String, ProductRow> productByMachine, Run run) {
        Map<String, Long> categoryId = rules.currentCategories().stream()
                .collect(Collectors.toMap(c -> c.getCode(), c -> c.getId()));
        Map<String, Long> existing = new HashMap<>();
        db.sql("select product_id, category_id, size_bytes, min(id) from technical_document group by 1, 2, 3")
                .query((rs, n) -> existing.put(rs.getLong(1) + ":" + rs.getLong(2) + ":" + rs.getLong(3),
                        rs.getLong(4))).list();
        for (Document m : machines) {
            ProductRow product = productByMachine.get(id(m));
            if (product == null) {
                continue;
            }
            int lost = 0;
            Set<String> seen = new HashSet<>();
            for (var category : CATEGORIES.entrySet()) {
                String[] path = category.getKey().split("\\.");
                Document group = m.get(path[0], Document.class);
                Document files = group == null ? null : group.get(path[1], Document.class);
                List<?> urls = files == null || files.get("links") == null ? List.of() : files.getList("links", Object.class);
                long cat = categoryId.get(category.getValue());
                for (Object o : urls) {
                    String url = String.valueOf(o);
                    String oldId = id(m) + "/" + path[1] + "/" + hash(url);
                    if (!seen.add(oldId)) {
                        continue;
                    }
                    if (run.done("DOCUMENT", oldId) != null) {
                        run.report.add("document: already in v3");
                        continue;
                    }
                    String key = resolve(url, run);
                    if (key == null) {
                        lost++;
                        continue;
                    }
                    long size = run.objects.get(key);
                    if (!product.documents.add(cat + ":" + size)) {
                        // same product, category and exact size: the same file, e.g. uploaded again in v2
                        Long same = existing.get(product.id + ":" + cat + ":" + size);
                        run.report.add("document: already in v3");
                        if (same != null) {
                            run.links.add(new Link("DOCUMENT", oldId, same, false));
                        }
                        continue;
                    }
                    run.documents.add(new DocumentJob(oldId, product, cat, key, url));
                }
            }
            if (lost > 0) {
                run.report.add("document: file not in the old bucket", lost);
                run.report.issue("machine", id(m), lost + " file link(s) with no file in the old bucket");
            }
        }
    }

    // ------------------------------------------------------------------------------------------ files

    /** The bucket key of a link the old application stored, or null when the bucket does not have the file. */
    private static String resolve(String url, Run run) {
        int at = url.indexOf("/" + DRIVE);
        Matcher files = FILES_PATH.matcher(url);
        String path = at >= 0 ? url.substring(at + 1) : files.find() ? DRIVE + files.group(1) : null;
        if (path == null) {
            return null;
        }
        for (String candidate : List.of(path, percentDecode(path))) {
            if (run.objects.containsKey(candidate)) {
                return candidate;
            }
            String key = run.keyByNfc.get(nfc(candidate));
            if (key != null) {
                return key;
            }
        }
        return null;
    }

    private void copyFiles(Run run, OldFiles files, int maxFiles) {
        for (ImageJob image : run.images) {
            try {
                copyImage(image, run, files);
            } catch (RuntimeException e) {
                failed(run, "logo/signature", image.oldId(), e);
            }
        }
        List<DocumentJob> jobs = maxFiles > 0 && run.documents.size() > maxFiles
                ? run.documents.subList(0, maxFiles) : run.documents;
        run.report.add("document: still to copy", run.documents.size() - jobs.size());
        AtomicInteger finished = new AtomicInteger();
        try (var pool = Executors.newFixedThreadPool(COPY_THREADS)) {
            for (DocumentJob job : jobs) {
                pool.submit(() -> {
                    try {
                        copyDocument(job, run, files);
                    } catch (RuntimeException e) {
                        failed(run, "document", job.oldId(), e);
                    }
                    int n = finished.incrementAndGet();
                    if (n % 250 == 0) {
                        log.info("documents: {}/{}", n, jobs.size());
                    }
                });
            }
        }
    }

    private void failed(Run run, String what, String oldId, RuntimeException e) {
        log.warn("{} {} failed: {}", what, oldId, e.toString());
        run.report.add(what + ": failed, the next run tries again");
        run.report.issue(what, oldId, "copy failed (" + e.getClass().getSimpleName() + ")");
        run.report.failed = true;
    }

    private void copyDocument(DocumentJob job, Run run, OldFiles files) {
        OldFiles.Content c = files.open(job.key()).orElseThrow(() -> new IllegalStateException("file disappeared"));
        String key = "manufacturers/" + job.product().manufacturerId + "/products/" + job.product().id + "/old-"
                + hash(job.oldId());
        String type = c.contentType() == null || c.contentType().isBlank() ? "application/octet-stream" : c.contentType();
        storage.put(key, new ByteArrayInputStream(c.bytes()), c.bytes().length, type);
        String filename = nfc(percentDecode(job.key().substring(job.key().lastIndexOf('/') + 1)));
        tx.executeWithoutResult(s -> {
            long id = db.sql("""
                    insert into technical_document (product_id, category_id, original_filename, content_type,
                        size_bytes, storage_key, legacy_url) values (?,?,?,?,?,?,?) returning id""")
                    .params(job.product().id, job.categoryId(), cut(filename, 255), cut(type, 255), c.bytes().length,
                            key, job.url().length() > 512 ? null : job.url())
                    .query(Long.class).single();
            db.sql("insert into old_import (entity, old_id, target_id, created) values ('DOCUMENT', ?, ?, true)")
                    .params(job.oldId(), id).update();
        });
        run.report.add("document: added");
    }

    private void copyImage(ImageJob job, Run run, OldFiles files) {
        String key = resolve(job.url(), run);
        Optional<OldFiles.Content> content = key == null ? Optional.empty() : files.open(key);
        byte[] b = content.map(OldFiles.Content::bytes).orElse(null);
        if (b != null && LegacyImporter.isWebp(b)) {
            b = LegacyImporter.webpToPng(b); // the PDF renderer takes PNG and JPEG only
        }
        String type = b == null ? null : LegacyImporter.imageType(b);
        if (type == null) {
            run.report.add(job.kind() + ": not available as PNG or JPEG");
            run.report.issue(job.kind(), job.oldId(), "not in the old bucket, or not an image; upload it in v3");
            return;
        }
        String target = "manufacturers/" + job.manufacturerId() + "/" + job.kind() + "-old";
        storage.put(target, new ByteArrayInputStream(b), b.length, type);
        db.sql("update manufacturer set " + job.kind() + "_key = ?, " + job.kind() + "_content_type = ? where id = ?")
                .params(target, type, job.manufacturerId()).update();
        run.report.add(job.kind() + ": added");
    }

    // ------------------------------------------------------------------------------------------ helpers

    private void insert(String into, String columns, String select, List<Map<String, Object>> rows) {
        for (int i = 0; i < rows.size(); i += CHUNK) {
            db.sql("insert into " + into + " select " + select + " from jsonb_to_recordset(?::jsonb) as r(" + columns + ")")
                    .param(json.write(rows.subList(i, Math.min(rows.size(), i + CHUNK)))).update();
        }
    }

    /** Bulk insert that hands back each new id with its natural key (the {@code keys} columns joined by ":"). */
    private void insertReturning(String into, String columns, String select, String keys,
                                 List<Map<String, Object>> rows, java.util.function.BiConsumer<Long, String> each) {
        for (int i = 0; i < rows.size(); i += CHUNK) {
            db.sql("insert into " + into + " select " + select + " from jsonb_to_recordset(?::jsonb) as r(" + columns
                            + ") returning id, concat_ws(':', " + keys + ")")
                    .param(json.write(rows.subList(i, Math.min(rows.size(), i + CHUNK))))
                    .query((rs, n) -> {
                        each.accept(rs.getLong(1), rs.getString(2));
                        return null;
                    }).list();
        }
    }

    private static Map<String, Object> row(Object... keysAndValues) {
        Map<String, Object> row = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            row.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return row;
    }

    private static String id(Document d) {
        return String.valueOf(d.get("_id"));
    }

    private static String text(Document d, String field) {
        Object v = d.get(field);
        return v == null ? "" : v.toString().replace("\u0000", "").strip();
    }

    private static List<Document> list(Document d, String field) {
        List<Document> l = d.getList(field, Document.class);
        return l == null ? List.of() : l;
    }

    private static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max).strip();
    }

    private static String nfc(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFC);
    }

    /** For comparing names: no case, accents, spaces or punctuation. */
    static String norm(String s) {
        return s == null ? "" : Normalizer.normalize(s.toLowerCase(), Normalizer.Form.NFD)
                .replaceAll("[^\\p{L}\\p{N}]+", "").replace('ς', 'σ');
    }

    private static String digits(String s) {
        return s == null ? "" : s.replaceAll("\\D", "");
    }

    private static boolean samePhone(String a, String b) {
        return a.length() >= 8 && b.length() >= 8 && a.substring(a.length() - 8).equals(b.substring(b.length() - 8));
    }

    /** Whether two normalised business names can belong to one business (typing differences, added legal form). */
    static boolean similar(String a, String b) {
        if (a.isEmpty() || b.isEmpty() || a.contains(b) || b.contains(a)) {
            return true;
        }
        int[] row = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            row[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            int diagonal = row[0];
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = Math.min(Math.min(row[j], row[j - 1]) + 1, diagonal + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                diagonal = row[j];
                row[j] = cost;
            }
        }
        return row[b.length()] <= Math.max(a.length(), b.length()) / 2;
    }

    private static String percentDecode(String s) {
        try {
            return URLDecoder.decode(s.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return s; // a plain "%" in a file name
        }
    }

    private static String hash(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(s.getBytes(StandardCharsets.UTF_8))).substring(0, 32);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private void writeReport(OldImportReport report) {
        try {
            Path dir = Path.of(props.reportDir() == null ? "migration-reports" : props.reportDir());
            Files.createDirectories(dir);
            Path file = dir.resolve("old-import-" + report.startedAt.toString().replace(":", "").replace(".", "") + ".md");
            Files.writeString(file, report.markdown());
            log.info("\n{}\n{} issues; report: {}", report.summary(), report.issues().size(), file.toAbsolutePath().normalize());
        } catch (IOException e) {
            log.error("could not write the import report", e);
        }
    }
}
