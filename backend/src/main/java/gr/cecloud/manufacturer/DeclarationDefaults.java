package gr.cecloud.manufacturer;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.ColumnTransformer;

/**
 * Per-manufacturer values copied into each new declaration (legacy {@code doc_configuration}). {@code fields}
 * holds template field values by field code (JSON), because the set of fields depends on the legal act.
 */
@Entity
@Table(name = "declaration_defaults")
public class DeclarationDefaults {

    @Id
    private Long manufacturerId;

    private String signaturePlace;

    @Column(columnDefinition = "jsonb")
    @ColumnTransformer(write = "?::jsonb")
    private String fields = "{}";

    protected DeclarationDefaults() {
    }

    public DeclarationDefaults(Long manufacturerId) {
        this.manufacturerId = manufacturerId;
    }

    public Long getManufacturerId() {
        return manufacturerId;
    }

    public String getSignaturePlace() {
        return signaturePlace;
    }

    public void setSignaturePlace(String signaturePlace) {
        this.signaturePlace = signaturePlace;
    }

    public String getFields() {
        return fields;
    }

    public void setFields(String fields) {
        this.fields = fields;
    }
}
