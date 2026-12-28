package gr.cecloud.rules;

import gr.cecloud.common.Errors;
import gr.cecloud.legalact.LegalAct;
import gr.cecloud.rules.RuleFiles.DeclarationTemplateFile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Picks the rule version in force on a date and parses rule content (cached: rule rows are immutable). */
@Service
@Transactional(readOnly = true)
public class RuleService {

    public static final String TECHNICAL_FILE = "TECHNICAL_FILE";

    private final DeclarationTemplateRepository templates;
    private final DossierStructureRepository structures;
    private final DocumentCategoryRepository categories;
    private final JsonMapper json;
    private final Clock clock;
    private final Map<Long, DeclarationTemplateFile> parsed = new ConcurrentHashMap<>();

    public RuleService(DeclarationTemplateRepository templates, DossierStructureRepository structures,
                       DocumentCategoryRepository categories, JsonMapper json, Clock clock) {
        this.templates = templates;
        this.structures = structures;
        this.categories = categories;
        this.json = json;
        this.clock = clock;
    }

    /**
     * The declaration template version of {@code act} in force on {@code date} (the declaration's issue date).
     *
     * @throws Errors.BusinessRuleException when no version is in force, e.g. a Machinery Directive 2006/42/EC
     *                                      declaration dated after its repeal on 20 January 2027
     */
    public DeclarationTemplate templateInForce(LegalAct act, LocalDate date) {
        return templates.findByLegalActIdOrderByVersion(act.getId()).stream()
                .filter(t -> t.inForceOn(date))
                .findFirst()
                .orElseThrow(() -> Errors.rule("declaration.noTemplateInForce", act.getName(), date.toString()));
    }

    public boolean hasTemplateInForce(LegalAct act, LocalDate date) {
        return templates.findByLegalActIdOrderByVersion(act.getId()).stream().anyMatch(t -> t.inForceOn(date));
    }

    public DeclarationTemplateFile parse(DeclarationTemplate t) {
        return parsed.computeIfAbsent(t.getId(), id -> json.readValue(t.getContent(), DeclarationTemplateFile.class));
    }

    /** Every declaration field declared by any template version, by code (later versions win). */
    public Map<String, RuleFiles.FieldDef> allFieldDefs() {
        Map<String, RuleFiles.FieldDef> all = new java.util.LinkedHashMap<>();
        templates.findAll().stream()
                .sorted(java.util.Comparator.comparing(DeclarationTemplate::getVersion))
                .forEach(t -> parse(t).fields().forEach(f -> all.put(f.code(), f)));
        return all;
    }

    /** The technical-file structure in force today. */
    public DossierStructure currentStructure() {
        LocalDate today = LocalDate.now(clock);
        return structures.findByCodeOrderByVersion(TECHNICAL_FILE).stream()
                .filter(s -> s.inForceOn(today))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("no technical-file structure in force on " + today));
    }

    public List<DocumentCategory> currentCategories() {
        return categories.findByStructureIdOrderBySortOrder(currentStructure().getId());
    }

    /** A category of the structure in force, for new uploads. */
    public DocumentCategory currentCategory(String code) {
        return categories.findByStructureIdAndCode(currentStructure().getId(), code)
                .orElseThrow(() -> Errors.rule("document.unknownCategory", code));
    }

    void clearCache() {
        parsed.clear();
    }
}
