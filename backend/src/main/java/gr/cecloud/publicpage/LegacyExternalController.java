package gr.cecloud.publicpage;

import gr.cecloud.common.Errors;
import gr.cecloud.declaration.DeclarationRepository;
import gr.cecloud.declaration.DeclarationService;
import gr.cecloud.document.DocumentControllers;
import gr.cecloud.document.DocumentService;
import gr.cecloud.document.TechnicalDocument;
import gr.cecloud.manufacturer.Manufacturer;
import gr.cecloud.manufacturer.ManufacturerRepository;
import gr.cecloud.product.Product;
import gr.cecloud.product.ProductRepository;
import gr.cecloud.unit.ProductUnit;
import gr.cecloud.unit.ProductUnitRepository;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * The legacy public API ({@code /api/external/**}) with the same paths and response shapes as CE Cloud v2,
 * so that anything built against it (the legacy public-ui behind printed QR codes) keeps working.
 * <p>
 * Differences, on purpose: the {@code userId} (the manufacturer's public UUID) and the machine id are now
 * checked against the serial number (legacy ignored both, bug B2), and file {@code url}s point to this
 * application instead of permanently public S3 objects (bug B1).
 */
@RestController
@RequestMapping("/api/external/users/{userId}/machines/{machineId}")
@Transactional(readOnly = true)
public class LegacyExternalController {

    /** Legacy {@code MachinePublicFile}. */
    public record MachinePublicFile(String fileName, String url, String subType) {
    }

    /** Legacy {@code MachinePublicFiles}. */
    public record MachinePublicFiles(List<MachinePublicFile> usageManual, List<MachinePublicFile> labelsAndSigns,
                                     List<MachinePublicFile> otherA, List<MachinePublicFile> otherB) {
    }

    private final ManufacturerRepository manufacturers;
    private final ProductRepository products;
    private final ProductUnitRepository units;
    private final DeclarationRepository declarations;
    private final DeclarationService declarationService;
    private final DocumentService documents;

    public LegacyExternalController(ManufacturerRepository manufacturers, ProductRepository products,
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
    public MachinePublicFiles machinePublicFiles(@PathVariable UUID userId, @PathVariable long machineId) {
        Product p = product(userId, machineId);
        List<TechnicalDocument> docs = documents.publicDocuments(p.getId());
        String base = "/api/external/users/" + userId + "/machines/" + machineId + "/files/";
        return new MachinePublicFiles(group(docs, "USAGE_MANUALS", base), group(docs, "LABELS_AND_SIGNS", base),
                group(docs, "OTHER_A", base), group(docs, "OTHER_B", base));
    }

    /** New: the download target of the {@code url}s above (legacy pointed at public S3 objects). */
    @GetMapping("/files/{fileId}")
    public ResponseEntity<InputStreamResource> file(@PathVariable UUID userId, @PathVariable long machineId,
                                                    @PathVariable long fileId) {
        Product p = product(userId, machineId);
        return DocumentControllers.attachment(documents.publicDownload(p.getId(), fileId));
    }

    @GetMapping("/serial-numbers/{snId}/doc")
    public Boolean docExists(@PathVariable UUID userId, @PathVariable long machineId, @PathVariable long snId) {
        Product p = product(userId, machineId);
        return declarations.existsByUnitId(unit(p, snId).getId());
    }

    @GetMapping("/serial-numbers/{snId}/doc/pdf")
    public ResponseEntity<byte[]> docPdf(@PathVariable UUID userId, @PathVariable long machineId,
                                         @PathVariable long snId) {
        Product p = product(userId, machineId);
        // Legacy served the PDF inline (shown in the browser), so it stays inline here.
        var pdf = declarationService.pdfForPublicPage(unit(p, snId), p);
        return ResponseEntity.ok().contentType(org.springframework.http.MediaType.APPLICATION_PDF)
                .cacheControl(org.springframework.http.CacheControl.noStore())
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION, org.springframework.http.ContentDisposition.inline().filename(pdf.filename()).build().toString())
                .body(pdf.bytes());
    }

    private Product product(UUID userId, long machineId) {
        Manufacturer m = manufacturers.findByPrintedId(userId).orElseThrow(Errors::notFound);
        return products.findByPrintedId(machineId, m.getId()).orElseThrow(Errors::notFound);
    }

    private ProductUnit unit(Product p, long snId) {
        return units.findByPrintedId(snId, p.getId()).orElseThrow(Errors::notFound);
    }

    private static List<MachinePublicFile> group(List<TechnicalDocument> docs, String code, String base) {
        return docs.stream().filter(d -> code.equals(d.getCategory().getCode()))
                .map(d -> new MachinePublicFile(d.getOriginalFilename(), base + d.getId(), code)).toList();
    }
}
