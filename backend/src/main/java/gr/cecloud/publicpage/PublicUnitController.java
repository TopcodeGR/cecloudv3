package gr.cecloud.publicpage;

import gr.cecloud.common.Errors;
import gr.cecloud.declaration.DeclarationControllers;
import gr.cecloud.declaration.DeclarationRepository;
import gr.cecloud.declaration.DeclarationService;
import gr.cecloud.document.DocumentControllers;
import gr.cecloud.document.DocumentService;
import gr.cecloud.document.TechnicalDocument;
import gr.cecloud.manufacturer.Manufacturer;
import gr.cecloud.manufacturer.ManufacturerRepository;
import gr.cecloud.product.Product;
import gr.cecloud.product.ProductRepository;
import gr.cecloud.rules.RuleFiles.Text;
import gr.cecloud.unit.ProductUnit;
import gr.cecloud.unit.ProductUnitRepository;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The page opened by the QR code on a machine plate, without login: the declaration PDF and the documents of
 * public categories (user manual, labels and signs, other files 1/2).
 * <p>
 * Every call validates the whole chain manufacturer public id ⟶ product ⟶ unit. The legacy endpoints ignored
 * the manufacturer id and the product id, so sequential ids exposed every declaration (bug B2); now the random
 * manufacturer UUID in the printed URL is required.
 */
@RestController
@RequestMapping("/api/public/units/{publicId}/{productId}/{unitId}")
@Transactional(readOnly = true)
public class PublicUnitController {

    public record PublicFile(Long id, String filename) {
    }

    public record PublicGroup(String categoryCode, Text label, List<PublicFile> files) {
    }

    public record PublicUnit(String productName, String serialNumber, String typeDesignation, boolean hasDeclaration,
                             List<PublicGroup> groups) {
    }

    record Chain(Manufacturer manufacturer, Product product, ProductUnit unit) {
    }

    private final ManufacturerRepository manufacturers;
    private final ProductRepository products;
    private final ProductUnitRepository units;
    private final DeclarationRepository declarations;
    private final DeclarationService declarationService;
    private final DocumentService documents;

    public PublicUnitController(ManufacturerRepository manufacturers, ProductRepository products,
                                ProductUnitRepository units, DeclarationRepository declarations,
                                DeclarationService declarationService, DocumentService documents) {
        this.manufacturers = manufacturers;
        this.products = products;
        this.units = units;
        this.declarations = declarations;
        this.declarationService = declarationService;
        this.documents = documents;
    }

    @GetMapping
    public PublicUnit unit(@PathVariable UUID publicId, @PathVariable long productId, @PathVariable long unitId) {
        Chain c = chain(publicId, productId, unitId);
        Map<String, PublicGroup> groups = new LinkedHashMap<>();
        for (TechnicalDocument d : documents.publicDocuments(c.product().getId())) {
            var cat = d.getCategory();
            groups.computeIfAbsent(cat.getCode(), k -> new PublicGroup(k, new Text(cat.getLabelEl(), cat.getLabelEn()),
                    new ArrayList<>())).files().add(new PublicFile(d.getId(), d.getOriginalFilename()));
        }
        return new PublicUnit(c.product().getName(), c.unit().getSerialNumber(), c.unit().getTypeDesignation(),
                declarations.existsByUnitId(c.unit().getId()), List.copyOf(groups.values()));
    }

    @GetMapping("/declaration.pdf")
    public ResponseEntity<byte[]> declaration(@PathVariable UUID publicId, @PathVariable long productId,
                                              @PathVariable long unitId) {
        Chain c = chain(publicId, productId, unitId);
        return DeclarationControllers.pdf(declarationService.pdfForPublicPage(c.unit(), c.product()));
    }

    @GetMapping("/documents/{documentId}")
    public ResponseEntity<InputStreamResource> document(@PathVariable UUID publicId, @PathVariable long productId,
                                                        @PathVariable long unitId, @PathVariable long documentId) {
        Chain c = chain(publicId, productId, unitId);
        return DocumentControllers.attachment(documents.publicDownload(c.product().getId(), documentId));
    }

    private Chain chain(UUID publicId, long productId, long unitId) {
        Manufacturer m = manufacturers.findByPrintedId(publicId).orElseThrow(Errors::notFound);
        Product p = products.findByPrintedId(productId, m.getId()).orElseThrow(Errors::notFound);
        ProductUnit u = units.findByPrintedId(unitId, p.getId()).orElseThrow(Errors::notFound);
        return new Chain(m, p, u);
    }
}
