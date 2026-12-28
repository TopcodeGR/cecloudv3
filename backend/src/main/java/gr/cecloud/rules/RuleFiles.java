package gr.cecloud.rules;

import java.time.LocalDate;
import java.util.List;

/**
 * Shapes of the versioned rule files in {@code resources/rules/**}. A file is immutable once loaded: only
 * {@code validTo} may be set later to close a version. A change in the law is a new file with a new version.
 */
public final class RuleFiles {

    private RuleFiles() {
    }

    /** Bilingual text. {@code en} may be null when the legal text exists only in Greek. */
    public record Text(String el, String en) {
    }

    /**
     * A declaration template (EU declaration of conformity / incorporation) for one legal act.
     *
     * @param legalAct  code of a {@code legal_act} row
     * @param ceMark    whether the CE marking is printed (not for partly completed machinery or GPSR)
     * @param fields    inputs specific to this legal act; the UI generates the declaration form from them
     * @param sections  numbered sections, printed in order; each kind is rendered by a {@code SectionKind} bean
     */
    public record DeclarationTemplateFile(
            String legalAct,
            int version,
            LocalDate validFrom,
            LocalDate validTo,
            String source,
            Text title,
            boolean ceMark,
            List<FieldDef> fields,
            List<SectionDef> sections) {
    }

    /** An input of a declaration. {@code type} names a {@code FieldType} bean (TEXT, LONG_TEXT). */
    public record FieldDef(String code, String type, Integer maxLength, boolean required, Text label) {
    }

    /**
     * @param kind   MANUFACTURER, STATEMENT, PRODUCT_NAME, TYPE_SERIAL, LEGISLATION, STANDARDS, FIELD, SIGNATURE
     * @param field  for FIELD: the {@link FieldDef#code()} whose value is printed
     * @param layout INLINE (label left, value right) or STACKED (label above value)
     * @param box    height of the value box: LINE or a CSS pixel height such as 56px
     */
    public record SectionDef(
            int number,
            String kind,
            String field,
            Text label,
            String layout,
            String box,
            Text compilerLabel,
            Text signedForLabel,
            Text placeDateLabel) {
    }

    /** The structure of a product's technical file: the document categories in force. */
    public record DossierStructureFile(
            String code,
            int version,
            LocalDate validFrom,
            LocalDate validTo,
            String source,
            List<CategoryDef> categories) {
    }

    /**
     * @param uploadedBy ADMIN (the consultancy compiles it) or MANUFACTURER (the client supplies it)
     * @param isPublic   shown on the public unit page reached from the QR code
     */
    public record CategoryDef(String code, String uploadedBy, @com.fasterxml.jackson.annotation.JsonProperty("public") boolean isPublic,
                              String group, Text label) {
    }
}
