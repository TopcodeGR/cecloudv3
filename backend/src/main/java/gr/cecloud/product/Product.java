package gr.cecloud.product;

import gr.cecloud.legalact.LegalAct;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;

/** A product model placed on the market under one legal act (legacy {@code machine}). */
@Entity
@Table(name = "product")
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long manufacturerId;
    private String name;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "legal_act_id")
    private LegalAct legalAct;

    /** Harmonised standards / technical specifications applied (free text, printed on the declaration). */
    private String standards = "";
    /** Further Union legislation, printed after the legal act (free text). */
    private String additionalLegislation;

    private Long legacyId;
    private Instant createdAt = Instant.now();
    private Instant updatedAt = Instant.now();

    protected Product() {
    }

    public Product(Long manufacturerId, String name, LegalAct legalAct, String standards, String additionalLegislation) {
        this.manufacturerId = manufacturerId;
        update(name, legalAct, standards, additionalLegislation);
    }

    public final void update(String name, LegalAct legalAct, String standards, String additionalLegislation) {
        this.name = name;
        this.legalAct = legalAct;
        this.standards = standards == null ? "" : standards;
        this.additionalLegislation = additionalLegislation;
    }

    @PreUpdate
    void touch() {
        updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Long getManufacturerId() {
        return manufacturerId;
    }

    public String getName() {
        return name;
    }

    public LegalAct getLegalAct() {
        return legalAct;
    }

    public String getStandards() {
        return standards;
    }

    public String getAdditionalLegislation() {
        return additionalLegislation;
    }

    public Long getLegacyId() {
        return legacyId;
    }
}
