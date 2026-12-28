package gr.cecloud.rules;

import gr.cecloud.legalact.LegalAct;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.ColumnTransformer;

import java.time.LocalDate;

/** One loaded version of a declaration template rule file. Rows are written only by {@link RuleLoader}. */
@Entity
@Table(name = "declaration_template")
public class DeclarationTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "legal_act_id")
    private LegalAct legalAct;

    private int version;
    private LocalDate validFrom;
    private LocalDate validTo;

    @Column(columnDefinition = "jsonb")
    @ColumnTransformer(write = "?::jsonb")
    private String content;

    private String contentHash;

    protected DeclarationTemplate() {
    }

    public DeclarationTemplate(LegalAct legalAct, int version, LocalDate validFrom, LocalDate validTo,
                               String content, String contentHash) {
        this.legalAct = legalAct;
        this.version = version;
        this.validFrom = validFrom;
        this.validTo = validTo;
        this.content = content;
        this.contentHash = contentHash;
    }

    public boolean inForceOn(LocalDate date) {
        return !date.isBefore(validFrom) && (validTo == null || !date.isAfter(validTo));
    }

    public Long getId() {
        return id;
    }

    public LegalAct getLegalAct() {
        return legalAct;
    }

    public int getVersion() {
        return version;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public LocalDate getValidTo() {
        return validTo;
    }

    public void setValidTo(LocalDate validTo) {
        this.validTo = validTo;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getContentHash() {
        return contentHash;
    }
}
