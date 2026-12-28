package gr.cecloud.declaration;

import gr.cecloud.rules.DeclarationTemplate;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import org.hibernate.annotations.ColumnTransformer;

import java.time.Instant;
import java.time.LocalDate;

/**
 * The EU declaration of conformity (or incorporation) of one unit (legacy {@code doc}). It keeps a foreign key
 * to the exact template version it is printed with: the version of the product's legal act in force on the
 * issue date. Template-specific values live in {@code fields} (JSON, by field code).
 */
@Entity
@Table(name = "declaration")
public class Declaration {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long unitId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "template_id")
    private DeclarationTemplate template;

    private LocalDate issueDate;
    private LocalDate productionDate;
    /** Legacy "production manager": the person who signs for the manufacturer. */
    private String signatoryName = "";
    private String signaturePlace = "";
    /** Stored and edited, but printed by no legacy template (bug B14, preserved). */
    private String beneficiaryName;

    @Column(columnDefinition = "jsonb")
    @ColumnTransformer(write = "?::jsonb")
    private String fields = "{}";

    private Long legacyId;
    private Instant createdAt = Instant.now();
    private Instant updatedAt = Instant.now();

    protected Declaration() {
    }

    public Declaration(Long unitId, DeclarationTemplate template, LocalDate issueDate, LocalDate productionDate) {
        this.unitId = unitId;
        this.template = template;
        this.issueDate = issueDate;
        this.productionDate = productionDate;
    }

    @PreUpdate
    void touch() {
        updatedAt = Instant.now();
    }

    public void update(DeclarationTemplate template, LocalDate issueDate, LocalDate productionDate,
                       String signatoryName, String signaturePlace, String beneficiaryName, String fields) {
        this.template = template;
        this.issueDate = issueDate;
        this.productionDate = productionDate;
        this.signatoryName = signatoryName;
        this.signaturePlace = signaturePlace;
        this.beneficiaryName = beneficiaryName;
        this.fields = fields;
    }

    public Long getId() {
        return id;
    }

    public Long getUnitId() {
        return unitId;
    }

    public DeclarationTemplate getTemplate() {
        return template;
    }

    public LocalDate getIssueDate() {
        return issueDate;
    }

    public LocalDate getProductionDate() {
        return productionDate;
    }

    public String getSignatoryName() {
        return signatoryName;
    }

    public String getSignaturePlace() {
        return signaturePlace;
    }

    public String getBeneficiaryName() {
        return beneficiaryName;
    }

    public String getFields() {
        return fields;
    }

    public Long getLegacyId() {
        return legacyId;
    }
}
