package gr.cecloud.legalact;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Reference row seeded by Flyway (V2__legal_acts.sql). Read-only for the application. */
@Entity
@Table(name = "legal_act")
public class LegalAct {

    @Id
    private Short id;
    private String code;
    private String name;
    private String declarationKind;
    private short sortOrder;
    private Long legacyDirectiveId;

    protected LegalAct() {
    }

    public Short getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getDeclarationKind() {
        return declarationKind;
    }

    public short getSortOrder() {
        return sortOrder;
    }

    public Long getLegacyDirectiveId() {
        return legacyDirectiveId;
    }
}
