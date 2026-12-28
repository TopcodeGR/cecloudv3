package gr.cecloud.document;

import gr.cecloud.rules.DocumentCategory;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * A document of a product's technical file (legacy {@code machine_file}). Today it is always an uploaded file
 * made outside the app; the category says who provides it and whether the public unit page shows it.
 */
@Entity
@Table(name = "technical_document")
public class TechnicalDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long productId;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "category_id")
    private DocumentCategory category;

    private String originalFilename;
    private String contentType;
    private long sizeBytes;
    private String storageKey;
    private String uploadedBy;
    private Instant uploadedAt;
    private Long legacyId;
    private String legacyUrl;

    protected TechnicalDocument() {
    }

    public TechnicalDocument(Long productId, DocumentCategory category, String originalFilename, String contentType,
                             long sizeBytes, String storageKey, String uploadedBy, Instant uploadedAt) {
        this.productId = productId;
        this.category = category;
        this.originalFilename = originalFilename;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.storageKey = storageKey;
        this.uploadedBy = uploadedBy;
        this.uploadedAt = uploadedAt;
    }

    public Long getId() {
        return id;
    }

    public Long getProductId() {
        return productId;
    }

    public DocumentCategory getCategory() {
        return category;
    }

    public String getOriginalFilename() {
        return originalFilename;
    }

    public String getContentType() {
        return contentType;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public String getUploadedBy() {
        return uploadedBy;
    }

    public Instant getUploadedAt() {
        return uploadedAt;
    }

    public Long getLegacyId() {
        return legacyId;
    }
}
