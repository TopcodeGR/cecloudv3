package gr.cecloud.rules;

import gr.cecloud.legalact.LegalAct;
import gr.cecloud.legalact.LegalActRepository;
import gr.cecloud.rules.RuleFiles.CategoryDef;
import gr.cecloud.rules.RuleFiles.DeclarationTemplateFile;
import gr.cecloud.rules.RuleFiles.DossierStructureFile;
import gr.cecloud.rules.RuleFiles.FieldDef;
import gr.cecloud.rules.RuleFiles.SectionDef;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Loads the versioned rule files into the database before the application accepts traffic.
 * <ul>
 *   <li>A new file (new code/version) is inserted.</li>
 *   <li>A file that was already loaded must be identical (hash of its canonical JSON without {@code validTo});
 *       otherwise startup fails. Only {@code validTo} may change, to close a version.</li>
 *   <li>Versions of the same rule set must not overlap in time; every referenced kind must exist in code.</li>
 * </ul>
 */
@Component
public class RuleLoader implements SmartInitializingSingleton {

    private static final Logger log = LoggerFactory.getLogger(RuleLoader.class);

    static final String DECLARATIONS = "classpath*:rules/declarations/*.json";
    static final String DOSSIER = "classpath*:rules/dossier/*.json";

    private final JsonMapper json;
    private final TransactionTemplate tx;
    private final LegalActRepository legalActs;
    private final DeclarationTemplateRepository templates;
    private final DossierStructureRepository structures;
    private final DocumentCategoryRepository categories;
    private final Map<String, SectionKind> sectionKinds;
    private final Set<String> fieldTypes;
    private final RuleService ruleService;

    public RuleLoader(JsonMapper json, TransactionTemplate tx, LegalActRepository legalActs,
                      DeclarationTemplateRepository templates, DossierStructureRepository structures,
                      DocumentCategoryRepository categories, List<SectionKind> sectionKinds,
                      List<FieldType> fieldTypes, RuleService ruleService) {
        this.json = json;
        this.tx = tx;
        this.legalActs = legalActs;
        this.templates = templates;
        this.structures = structures;
        this.categories = categories;
        this.sectionKinds = sectionKinds.stream().collect(Collectors.toMap(SectionKind::kind, k -> k));
        this.fieldTypes = fieldTypes.stream().map(FieldType::type).collect(Collectors.toSet());
        this.ruleService = ruleService;
    }

    @Override
    public void afterSingletonsInstantiated() {
        tx.executeWithoutResult(status -> {
            int d = loadDeclarationTemplates();
            int s = loadDossierStructures();
            log.info("rules loaded: {} declaration template file(s), {} dossier structure file(s)", d, s);
        });
        ruleService.clearCache();
    }

    private int loadDeclarationTemplates() {
        Map<String, List<DeclarationTemplateFile>> byAct = new HashMap<>();
        List<Resource> resources = resources(DECLARATIONS);
        for (Resource r : resources) {
            JsonNode tree = readTree(r);
            DeclarationTemplateFile f = json.treeToValue(tree, DeclarationTemplateFile.class);
            validate(f, r);
            LegalAct act = legalActs.findByCode(f.legalAct()).orElseThrow(() -> fail(r,
                    "unknown legal act '" + f.legalAct() + "' (add it with a Flyway migration first)"));
            String hash = hash(tree);
            String content = json.writeValueAsString(tree);
            var existing = templates.findByLegalActIdAndVersion(act.getId(), f.version());
            if (existing.isEmpty()) {
                templates.save(new DeclarationTemplate(act, f.version(), f.validFrom(), f.validTo(), content, hash));
                log.info("declaration template {} v{} loaded", f.legalAct(), f.version());
            } else {
                DeclarationTemplate t = existing.get();
                if (!t.getContentHash().equals(hash)) {
                    throw fail(r, "content changed after it was loaded; only validTo may change. "
                            + "Publish a new version file instead.");
                }
                if (!java.util.Objects.equals(t.getValidTo(), f.validTo())) {
                    log.warn("declaration template {} v{}: validTo {} -> {}", f.legalAct(), f.version(),
                            t.getValidTo(), f.validTo());
                    t.setValidTo(f.validTo());
                    t.setContent(content);
                }
            }
            byAct.computeIfAbsent(f.legalAct(), k -> new ArrayList<>()).add(f);
        }
        byAct.forEach((act, files) -> checkNoOverlap(act, files.stream()
                .map(f -> new Window(f.version(), f.validFrom(), f.validTo())).toList()));
        return resources.size();
    }

    private int loadDossierStructures() {
        Map<String, List<Window>> byCode = new HashMap<>();
        List<Resource> resources = resources(DOSSIER);
        for (Resource r : resources) {
            JsonNode tree = readTree(r);
            DossierStructureFile f = json.treeToValue(tree, DossierStructureFile.class);
            validate(f, r);
            String hash = hash(tree);
            String content = json.writeValueAsString(tree);
            var existing = structures.findByCodeAndVersion(f.code(), f.version());
            if (existing.isEmpty()) {
                DossierStructure s = structures.save(new DossierStructure(f.code(), f.version(), f.validFrom(),
                        f.validTo(), content, hash));
                int order = 0;
                for (CategoryDef c : f.categories()) {
                    categories.save(new DocumentCategory(s, c.code(), c.uploadedBy(), c.isPublic(), c.group(),
                            c.label().el(), c.label().en(), order += 10));
                }
                log.info("dossier structure {} v{} loaded ({} categories)", f.code(), f.version(),
                        f.categories().size());
            } else {
                DossierStructure s = existing.get();
                if (!s.getContentHash().equals(hash)) {
                    throw fail(r, "content changed after it was loaded; only validTo may change. "
                            + "Publish a new version file instead.");
                }
                if (!java.util.Objects.equals(s.getValidTo(), f.validTo())) {
                    s.setValidTo(f.validTo());
                    s.setContent(content);
                }
            }
            byCode.computeIfAbsent(f.code(), k -> new ArrayList<>())
                    .add(new Window(f.version(), f.validFrom(), f.validTo()));
        }
        byCode.forEach(this::checkNoOverlap);
        return resources.size();
    }

    // ------------------------------------------------------------------------------------------ validation

    private void validate(DeclarationTemplateFile f, Resource r) {
        if (f.legalAct() == null || f.version() < 1 || f.validFrom() == null || f.title() == null
                || f.sections() == null || f.sections().isEmpty()) {
            throw fail(r, "legalAct, version >= 1, validFrom, title and sections are required");
        }
        if (f.validTo() != null && f.validTo().isBefore(f.validFrom())) {
            throw fail(r, "validTo is before validFrom");
        }
        Set<String> fieldCodes = new HashSet<>();
        for (FieldDef field : f.fields() == null ? List.<FieldDef>of() : f.fields()) {
            if (!fieldTypes.contains(field.type())) {
                throw fail(r, "unknown field type '" + field.type() + "' (no FieldType bean)");
            }
            if (field.label() == null || field.label().el() == null || !fieldCodes.add(field.code())) {
                throw fail(r, "field '" + field.code() + "' needs a unique code and a Greek label");
            }
        }
        int expected = 1;
        for (SectionDef s : f.sections()) {
            if (s.number() != expected++) {
                throw fail(r, "sections must be numbered 1..n in order");
            }
            SectionKind kind = sectionKinds.get(s.kind());
            if (kind == null) {
                throw fail(r, "unknown section kind '" + s.kind() + "' (no SectionKind bean)");
            }
            if ("FIELD".equals(s.kind()) && !fieldCodes.contains(s.field())) {
                throw fail(r, "section " + s.number() + " prints undeclared field '" + s.field() + "'");
            }
            try {
                kind.check(s, f);
            } catch (IllegalStateException e) {
                throw fail(r, "section " + s.number() + ": " + e.getMessage());
            }
        }
        if (!r.getFilename().equals(f.legalAct() + ".v" + f.version() + ".json")) {
            throw fail(r, "file name must be <legalAct>.v<version>.json");
        }
    }

    private void validate(DossierStructureFile f, Resource r) {
        if (f.code() == null || f.version() < 1 || f.validFrom() == null || f.categories() == null
                || f.categories().isEmpty()) {
            throw fail(r, "code, version >= 1, validFrom and categories are required");
        }
        Set<String> codes = new HashSet<>();
        for (CategoryDef c : f.categories()) {
            if (!codes.add(c.code())) {
                throw fail(r, "duplicate category " + c.code());
            }
            if (!Set.of(DocumentCategory.ADMIN, DocumentCategory.MANUFACTURER).contains(c.uploadedBy())) {
                throw fail(r, "category " + c.code() + ": uploadedBy must be ADMIN or MANUFACTURER");
            }
            if (c.label() == null || c.label().el() == null || c.label().en() == null || c.group() == null) {
                throw fail(r, "category " + c.code() + ": group and labels el/en are required");
            }
        }
    }

    record Window(int version, java.time.LocalDate from, java.time.LocalDate to) {
    }

    private void checkNoOverlap(String code, List<Window> windows) {
        List<Window> sorted = windows.stream().sorted(Comparator.comparing(Window::from)).toList();
        for (int i = 1; i < sorted.size(); i++) {
            Window prev = sorted.get(i - 1);
            Window cur = sorted.get(i);
            if (prev.to() == null || !prev.to().isBefore(cur.from())) {
                throw new IllegalStateException("Rule set " + code + ": version " + prev.version()
                        + " overlaps version " + cur.version() + " (close the older one with validTo)");
            }
        }
    }

    // ------------------------------------------------------------------------------------------ helpers

    private static List<Resource> resources(String pattern) {
        try {
            Resource[] found = new PathMatchingResourcePatternResolver().getResources(pattern);
            List<Resource> list = new ArrayList<>(List.of(found));
            list.sort(Comparator.comparing(Resource::getFilename));
            return list;
        } catch (IOException e) {
            throw new IllegalStateException("cannot list " + pattern, e);
        }
    }

    private JsonNode readTree(Resource r) {
        try (InputStream in = r.getInputStream()) {
            return json.readTree(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw fail(r, "unreadable: " + e.getMessage());
        }
    }

    /** sha-256 of the canonical JSON (keys sorted recursively) without {@code validTo}. */
    String hash(JsonNode tree) {
        JsonNode copy = tree.deepCopy();
        if (copy instanceof ObjectNode o) {
            o.remove("validTo");
        }
        String canonical = json.writeValueAsString(canonicalize(copy));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private Object canonicalize(JsonNode node) {
        if (node.isObject()) {
            Map<String, Object> sorted = new TreeMap<>();
            node.properties().forEach(e -> sorted.put(e.getKey(), canonicalize(e.getValue())));
            return sorted;
        }
        if (node.isArray()) {
            List<Object> list = new ArrayList<>();
            node.forEach(n -> list.add(canonicalize(n)));
            return list;
        }
        return node;
    }

    private static IllegalStateException fail(Resource r, String message) {
        return new IllegalStateException("Rule file " + r.getFilename() + ": " + message);
    }
}
