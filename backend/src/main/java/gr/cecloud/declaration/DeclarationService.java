package gr.cecloud.declaration;

import gr.cecloud.common.Errors;
import gr.cecloud.common.Json;
import gr.cecloud.declaration.DeclarationDto.Detail;
import gr.cecloud.declaration.DeclarationDto.FormField;
import gr.cecloud.declaration.DeclarationDto.Save;
import gr.cecloud.declaration.DeclarationDto.TemplateInfo;
import gr.cecloud.manufacturer.DeclarationDefaultsRepository;
import gr.cecloud.manufacturer.Manufacturer;
import gr.cecloud.manufacturer.ManufacturerRepository;
import gr.cecloud.product.Product;
import gr.cecloud.product.ProductService;
import gr.cecloud.rules.DeclarationData;
import gr.cecloud.rules.DeclarationTemplate;
import gr.cecloud.rules.FieldType;
import gr.cecloud.rules.RuleFiles.DeclarationTemplateFile;
import gr.cecloud.rules.RuleFiles.FieldDef;
import gr.cecloud.rules.RuleService;
import gr.cecloud.security.AccessScope;
import gr.cecloud.storage.BlobStorage;
import gr.cecloud.unit.ProductUnit;
import gr.cecloud.unit.UnitService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional
public class DeclarationService {

    public record Pdf(String filename, byte[] bytes) {
    }

    private final DeclarationRepository declarations;
    private final UnitService units;
    private final ProductService products;
    private final ManufacturerRepository manufacturers;
    private final DeclarationDefaultsRepository defaults;
    private final RuleService rules;
    private final Map<String, FieldType> fieldTypes;
    private final DeclarationPdfRenderer renderer;
    private final BlobStorage storage;
    private final Json json;
    private final Clock clock;
    private final String compilerStamp;

    public DeclarationService(DeclarationRepository declarations, UnitService units, ProductService products,
                              ManufacturerRepository manufacturers, DeclarationDefaultsRepository defaults,
                              RuleService rules, List<FieldType> fieldTypes, DeclarationPdfRenderer renderer,
                              BlobStorage storage, Json json, Clock clock) {
        this.declarations = declarations;
        this.units = units;
        this.products = products;
        this.manufacturers = manufacturers;
        this.defaults = defaults;
        this.rules = rules;
        this.fieldTypes = fieldTypes.stream().collect(Collectors.toMap(FieldType::type, Function.identity()));
        this.renderer = renderer;
        this.storage = storage;
        this.json = json;
        this.clock = clock;
        this.compilerStamp = DeclarationPdfRenderer.dataUri("image/png",
                DeclarationPdfRenderer.classpath("declaration-assets/compiler-stamp.png"));
    }

    @Transactional(readOnly = true)
    public Detail get(long unitId, AccessScope scope) {
        ProductUnit unit = units.load(unitId, scope);
        Declaration d = declarations.findByUnitId(unitId).orElseThrow(Errors::notFound);
        return detail(unit, products.load(unit.getProductId(), scope), d);
    }

    /**
     * Creates the declaration of a unit, dated today, from the manufacturer's declaration defaults (legacy
     * "Δημιουργία"); the manufacturer then completes it.
     */
    public Detail create(long unitId, AccessScope scope) {
        ProductUnit unit = units.load(unitId, scope);
        if (declarations.existsByUnitId(unitId)) {
            throw Errors.rule("declaration.exists");
        }
        Product product = products.load(unit.getProductId(), scope);
        LocalDate today = LocalDate.now(clock);
        DeclarationTemplate template = rules.templateInForce(product.getLegalAct(), today);
        DeclarationTemplateFile file = rules.parse(template);
        var d = defaults.findById(product.getManufacturerId());
        Map<String, String> defaultFields = d.map(x -> json.toStringMap(x.getFields())).orElse(Map.of());
        Map<String, String> fields = new LinkedHashMap<>();
        for (FieldDef f : file.fields()) {
            if (defaultFields.get(f.code()) != null) {
                fields.put(f.code(), defaultFields.get(f.code()));
            }
        }
        Declaration decl = new Declaration(unitId, template, today, today);
        decl.update(template, today, today, "", d.map(x -> x.getSignaturePlace()).filter(s -> s != null)
                .orElse(""), null, json.write(fields));
        decl = declarations.save(decl);
        return detail(unit, product, decl);
    }

    /**
     * Saves the declaration. The template version is re-selected from the issue date, so a declaration is
     * always printed with the version of its legal act in force on that date; values of fields that the
     * version does not declare (e.g. migrated legacy values) are kept untouched.
     */
    public Detail update(long unitId, Save body, AccessScope scope) {
        ProductUnit unit = units.load(unitId, scope);
        Declaration decl = declarations.findByUnitId(unitId).orElseThrow(() -> Errors.rule("declaration.missing"));
        Product product = products.load(unit.getProductId(), scope);
        DeclarationTemplate template = rules.templateInForce(product.getLegalAct(), body.issueDate());
        DeclarationTemplateFile file = rules.parse(template);
        Map<String, String> fields = json.toStringMap(decl.getFields());
        Map<String, String> input = body.fields() == null ? Map.of() : body.fields();
        for (FieldDef f : file.fields()) {
            String raw = input.get(f.code());
            String value = raw == null || raw.isBlank() ? null : raw.trim();
            String error = fieldTypes.get(f.type()).validate(value, f);
            if (error != null) {
                throw Errors.rule(error);
            }
            if (value == null) {
                fields.remove(f.code());
            } else {
                fields.put(f.code(), value);
            }
        }
        decl.update(template, body.issueDate(), body.productionDate(), trim(body.signatoryName()),
                trim(body.signaturePlace()), blankToNull(body.beneficiaryName()), json.write(fields));
        return detail(unit, product, decl);
    }

    /** Renders the PDF with the template version stored on the declaration. */
    @Transactional(readOnly = true)
    public Pdf pdf(long unitId, AccessScope scope) {
        ProductUnit unit = units.load(unitId, scope);
        Declaration d = declarations.findByUnitId(unitId).orElseThrow(Errors::notFound);
        Product p = products.load(unit.getProductId(), scope);
        return render(unit, p, d);
    }

    /** Used by the public unit page after it has validated the QR-code address. */
    @Transactional(readOnly = true)
    public Pdf pdfForPublicPage(ProductUnit unit, Product product) {
        Declaration d = declarations.findByUnitId(unit.getId()).orElseThrow(Errors::notFound);
        return render(unit, product, d);
    }

    private Pdf render(ProductUnit unit, Product p, Declaration d) {
        Manufacturer m = manufacturers.findById(p.getManufacturerId()).orElseThrow(Errors::notFound);
        DeclarationTemplateFile file = rules.parse(d.getTemplate());
        DeclarationData data = new DeclarationData(m.getBusinessName(), m.getStreet(), m.getStreetNumber(),
                m.getCity(), m.getPostalCode(), p.getName(), p.getLegalAct().getName(), p.getAdditionalLegislation(),
                p.getStandards(), unit.getTypeDesignation(), unit.getSerialNumber(), d.getIssueDate(),
                d.getSignatoryName(), d.getSignaturePlace(), json.toStringMap(d.getFields()),
                image(m.getLogoKey(), m.getLogoContentType()), image(m.getSignatureKey(), m.getSignatureContentType()),
                compilerStamp);
        String safeSerial = unit.getSerialNumber().replaceAll("[^A-Za-z0-9._-]", "_");
        return new Pdf("declaration-" + safeSerial + ".pdf", renderer.render(file, data));
    }

    /** Images missing from storage (e.g. migrated before files were copied) are left out of the PDF. */
    private String image(String key, String contentType) {
        if (key == null) {
            return null;
        }
        return storage.get(key).map(in -> {
            try (InputStream s = in) {
                return DeclarationPdfRenderer.dataUri(contentType == null ? "image/png" : contentType, s.readAllBytes());
            } catch (IOException e) {
                return null;
            }
        }).orElse(null);
    }

    private Detail detail(ProductUnit unit, Product product, Declaration d) {
        DeclarationTemplate t = d.getTemplate();
        DeclarationTemplateFile file = rules.parse(t);
        List<FormField> form = file.fields().stream()
                .map(f -> new FormField(f.code(), f.type(), f.required(), f.maxLength(), f.label())).toList();
        TemplateInfo info = new TemplateInfo(t.getLegalAct().getCode(), t.getLegalAct().getName(),
                t.getLegalAct().getDeclarationKind(), t.getVersion(), t.getValidFrom(), t.getValidTo(), file.title(),
                form);
        return new Detail(unit.getId(), product.getId(), product.getName(), unit.getSerialNumber(),
                unit.getTypeDesignation(), d.getIssueDate(), d.getProductionDate(), d.getSignatoryName(),
                d.getSignaturePlace(), d.getBeneficiaryName(), json.toStringMap(d.getFields()), info,
                d.getLegacyId() != null);
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
