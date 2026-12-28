package gr.cecloud.unit;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** One produced unit of a product: type designation + serial number (legacy {@code serial_number}). */
@Entity
@Table(name = "product_unit")
public class ProductUnit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long productId;
    private String serialNumber;
    private String typeDesignation;
    private Long legacyId;
    private Instant createdAt = Instant.now();

    protected ProductUnit() {
    }

    public ProductUnit(Long productId, String serialNumber) {
        this.productId = productId;
        this.serialNumber = serialNumber;
    }

    public void update(String serialNumber, String typeDesignation) {
        this.serialNumber = serialNumber;
        this.typeDesignation = typeDesignation;
    }

    public Long getId() {
        return id;
    }

    public Long getProductId() {
        return productId;
    }

    public String getSerialNumber() {
        return serialNumber;
    }

    public String getTypeDesignation() {
        return typeDesignation;
    }

    public Long getLegacyId() {
        return legacyId;
    }
}
