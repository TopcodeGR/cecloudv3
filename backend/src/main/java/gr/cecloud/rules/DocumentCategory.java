package gr.cecloud.rules;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** A category of the technical file, belonging to one version of the dossier structure. */
@Entity
@Table(name = "document_category")
public class DocumentCategory {

    public static final String ADMIN = "ADMIN";
    public static final String MANUFACTURER = "MANUFACTURER";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "dossier_structure_id")
    private DossierStructure structure;

    private String code;
    private String uploadedBy;
    @Column(name = "is_public")
    private boolean isPublic;
    private String categoryGroup;
    private String labelEl;
    private String labelEn;
    private int sortOrder;

    protected DocumentCategory() {
    }

    public DocumentCategory(DossierStructure structure, String code, String uploadedBy, boolean isPublic,
                            String categoryGroup, String labelEl, String labelEn, int sortOrder) {
        this.structure = structure;
        this.code = code;
        this.uploadedBy = uploadedBy;
        this.isPublic = isPublic;
        this.categoryGroup = categoryGroup;
        this.labelEl = labelEl;
        this.labelEn = labelEn;
        this.sortOrder = sortOrder;
    }

    public Long getId() {
        return id;
    }

    public DossierStructure getStructure() {
        return structure;
    }

    public String getCode() {
        return code;
    }

    public String getUploadedBy() {
        return uploadedBy;
    }

    public boolean isPublic() {
        return isPublic;
    }

    public String getCategoryGroup() {
        return categoryGroup;
    }

    public String getLabelEl() {
        return labelEl;
    }

    public String getLabelEn() {
        return labelEn;
    }

    public int getSortOrder() {
        return sortOrder;
    }
}
