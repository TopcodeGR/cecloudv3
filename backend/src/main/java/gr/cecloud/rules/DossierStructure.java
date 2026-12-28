package gr.cecloud.rules;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.ColumnTransformer;

import java.time.LocalDate;

/** One loaded version of the technical-file structure rule file. */
@Entity
@Table(name = "dossier_structure")
public class DossierStructure {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String code;
    private int version;
    private LocalDate validFrom;
    private LocalDate validTo;

    @Column(columnDefinition = "jsonb")
    @ColumnTransformer(write = "?::jsonb")
    private String content;

    private String contentHash;

    protected DossierStructure() {
    }

    public DossierStructure(String code, int version, LocalDate validFrom, LocalDate validTo, String content,
                            String contentHash) {
        this.code = code;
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

    public String getCode() {
        return code;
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

    public void setContent(String content) {
        this.content = content;
    }

    public String getContentHash() {
        return contentHash;
    }
}
