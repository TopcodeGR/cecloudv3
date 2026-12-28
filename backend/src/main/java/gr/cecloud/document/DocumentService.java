package gr.cecloud.document;

import gr.cecloud.common.Errors;
import gr.cecloud.config.AppProperties;
import gr.cecloud.document.DocumentDto.Category;
import gr.cecloud.document.DocumentDto.Download;
import gr.cecloud.document.DocumentDto.Item;
import gr.cecloud.document.DocumentDto.TechnicalFile;
import gr.cecloud.product.Product;
import gr.cecloud.product.ProductService;
import gr.cecloud.rules.DocumentCategory;
import gr.cecloud.rules.RuleService;
import gr.cecloud.security.AccessScope;
import gr.cecloud.storage.BlobStorage;
import gr.cecloud.storage.TransactionalBlobs;
import gr.cecloud.storage.Uploads;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The technical file of a product. The administrator (the consultancy) manages every category; a manufacturer
 * sees every document of its own products and uploads/deletes only in the categories marked MANUFACTURER.
 */
@Service
@Transactional
public class DocumentService {

    private final TechnicalDocumentRepository documents;
    private final ProductService products;
    private final RuleService rules;
    private final BlobStorage storage;
    private final TransactionalBlobs blobs;
    private final AppProperties props;
    private final Clock clock;

    public DocumentService(TechnicalDocumentRepository documents, ProductService products, RuleService rules,
                           BlobStorage storage, TransactionalBlobs blobs, AppProperties props, Clock clock) {
        this.documents = documents;
        this.products = products;
        this.rules = rules;
        this.storage = storage;
        this.blobs = blobs;
        this.props = props;
        this.clock = clock;
    }

    static boolean mayChange(DocumentCategory c, AccessScope scope) {
        return scope.isAdmin() || DocumentCategory.MANUFACTURER.equals(c.getUploadedBy());
    }

    @Transactional(readOnly = true)
    public TechnicalFile technicalFile(long productId, AccessScope scope) {
        products.load(productId, scope);
        List<TechnicalDocument> docs = documents.findByProductIdOrderByCategorySortOrderAscOriginalFilenameAsc(productId);
        Map<String, Category> categories = new LinkedHashMap<>();
        List<DocumentCategory> current = rules.currentCategories();
        Set<Long> currentIds = current.stream().map(DocumentCategory::getId).collect(Collectors.toSet());
        current.forEach(c -> categories.put(c.getCode(), Category.of(c, mayChange(c, scope), true)));
        docs.stream().map(TechnicalDocument::getCategory).filter(c -> !currentIds.contains(c.getId()))
                .forEach(c -> categories.putIfAbsent(c.getCode(), Category.of(c, false, false)));
        List<Item> items = new ArrayList<>();
        for (TechnicalDocument d : docs) {
            items.add(new Item(d.getId(), d.getCategory().getCode(), d.getOriginalFilename(), d.getContentType(),
                    d.getSizeBytes(), d.getUploadedAt(), mayChange(d.getCategory(), scope), d.getLegacyId() != null));
        }
        return new TechnicalFile(List.copyOf(categories.values()), items);
    }

    public Item upload(long productId, String categoryCode, MultipartFile file, AccessScope scope) {
        Product product = products.load(productId, scope);
        DocumentCategory category = rules.currentCategory(categoryCode);
        if (!mayChange(category, scope)) {
            throw Errors.rule("document.categoryNotAllowed");
        }
        Uploads.requireDocument(file, props.files().maxSize());
        String filename = Uploads.cleanFilename(file.getOriginalFilename());
        String contentType = file.getContentType() == null || file.getContentType().isBlank()
                ? "application/octet-stream" : file.getContentType();
        // The key never contains the user's file name (legacy keys did, which allowed silent overwrites).
        String key = "manufacturers/" + product.getManufacturerId() + "/products/" + productId + "/" + UUID.randomUUID();
        try (InputStream in = file.getInputStream()) {
            blobs.put(key, in, file.getSize(), contentType);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        String role = scope.isAdmin() ? DocumentCategory.ADMIN : DocumentCategory.MANUFACTURER;
        TechnicalDocument d = documents.save(new TechnicalDocument(productId, category, filename, contentType,
                file.getSize(), key, role, clock.instant()));
        return new Item(d.getId(), category.getCode(), filename, contentType, d.getSizeBytes(), d.getUploadedAt(),
                true, false);
    }

    public void delete(long documentId, AccessScope scope) {
        TechnicalDocument d = load(documentId, scope);
        if (!mayChange(d.getCategory(), scope)) {
            throw Errors.rule("document.categoryNotAllowed");
        }
        documents.delete(d);
        blobs.deleteAfterCommit(d.getStorageKey());
    }

    @Transactional(readOnly = true)
    public Download download(long documentId, AccessScope scope) {
        return open(load(documentId, scope));
    }

    /** For the public unit page: only documents of public categories of that product. */
    @Transactional(readOnly = true)
    public List<TechnicalDocument> publicDocuments(long productId) {
        return documents.findByProductIdOrderByCategorySortOrderAscOriginalFilenameAsc(productId).stream()
                .filter(d -> d.getCategory().isPublic()).toList();
    }

    @Transactional(readOnly = true)
    public Download publicDownload(long productId, long documentId) {
        TechnicalDocument d = documents.findById(documentId)
                .filter(x -> x.getProductId() == productId && x.getCategory().isPublic())
                .orElseThrow(Errors::notFound);
        return open(d);
    }

    private Download open(TechnicalDocument d) {
        InputStream in = storage.get(d.getStorageKey()).orElseThrow(Errors::notFound);
        return new Download(d.getOriginalFilename(), d.getContentType(), d.getSizeBytes(), in);
    }

    private TechnicalDocument load(long documentId, AccessScope scope) {
        TechnicalDocument d = documents.findById(documentId).orElseThrow(Errors::notFound);
        products.load(d.getProductId(), scope);
        return d;
    }
}
