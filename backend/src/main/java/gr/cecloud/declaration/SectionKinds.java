package gr.cecloud.declaration;

import gr.cecloud.rules.DeclarationData;
import gr.cecloud.rules.RuleFiles.DeclarationTemplateFile;
import gr.cecloud.rules.RuleFiles.SectionDef;
import gr.cecloud.rules.RuleFiles.Text;
import gr.cecloud.rules.SectionKind;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The section kinds a declaration template can use. Each kind is one bean; output is XHTML for
 * {@link DeclarationPdfRenderer}. The markup reproduces the legacy layout: a bilingual numbered label and a
 * grey value box, either beside the label (INLINE) or under it (STACKED).
 */
public final class SectionKinds {

    private SectionKinds() {
    }

    static String esc(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder b = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            switch (c) {
                case '<' -> b.append("&lt;");
                case '>' -> b.append("&gt;");
                case '&' -> b.append("&amp;");
                case '"' -> b.append("&quot;");
                case '\'' -> b.append("&#39;");
                case '\n' -> b.append("<br/>");
                case '\r' -> {
                }
                default -> b.append(c);
            }
        }
        return b.toString();
    }

    /** Legacy Handlebars printed missing values as empty strings; so do we. */
    static String nz(String s) {
        return s == null ? "" : s;
    }

    static String bilingual(Text t) {
        if (t == null) {
            return "";
        }
        return t.en() == null ? esc(t.el()) : esc(t.el()) + "<br/>" + esc(t.en());
    }

    static String label(SectionDef s) {
        return "<p class=\"label\"><b>" + s.number() + ". </b>" + bilingual(s.label()) + "</p>";
    }

    static String box(SectionDef s, String valueHtml) {
        // the renderer sets the minimum height of .h56px etc.; the box grows with its text
        String cls = s.box() == null ? "box" : "LINE".equals(s.box()) ? "box line" : "box h" + s.box();
        return "<div class=\"" + cls + "\"><p>" + valueHtml + "</p></div>";
    }

    static String labelled(SectionDef s, String valueHtml) {
        if ("INLINE".equals(s.layout())) {
            return "<table class=\"inline\"><tr><td class=\"inline-label\">" + label(s) + "</td><td>"
                    + box(s, valueHtml) + "</td></tr></table>";
        }
        return "<div class=\"stacked\">" + label(s) + box(s, valueHtml) + "</div>";
    }

    static void requireLayout(SectionDef s) {
        if (!Set.of("INLINE", "STACKED").contains(s.layout())) {
            throw new IllegalStateException("layout must be INLINE or STACKED");
        }
        if (s.box() == null || !(s.box().equals("LINE") || s.box().matches("\\d{1,3}px"))) {
            throw new IllegalStateException("box must be LINE or a pixel height such as 56px");
        }
    }

    /** 1. Name and address of the manufacturer: "name, street number, city, postal code" (legacy order). */
    @Component
    public static class Manufacturer implements SectionKind {
        public String kind() {
            return "MANUFACTURER";
        }

        public void check(SectionDef s, DeclarationTemplateFile f) {
            requireLayout(s);
        }

        public String render(SectionDef s, DeclarationData d) {
            String value = nz(d.businessName()) + ", " + nz(d.street()) + " " + nz(d.streetNumber()) + ", "
                    + nz(d.city()) + ", " + nz(d.postalCode());
            return labelled(s, esc(value));
        }
    }

    /** A fixed legal statement, printed as is. */
    @Component
    public static class Statement implements SectionKind {
        public String kind() {
            return "STATEMENT";
        }

        public String render(SectionDef s, DeclarationData d) {
            return "<div class=\"stacked\">" + label(s) + "</div>";
        }
    }

    @Component
    public static class ProductName implements SectionKind {
        public String kind() {
            return "PRODUCT_NAME";
        }

        public void check(SectionDef s, DeclarationTemplateFile f) {
            requireLayout(s);
        }

        public String render(SectionDef s, DeclarationData d) {
            return labelled(s, esc(d.productName()));
        }
    }

    /** Type and serial number, legacy format "{type} SN: {serial}". */
    @Component
    public static class TypeSerial implements SectionKind {
        public String kind() {
            return "TYPE_SERIAL";
        }

        public void check(SectionDef s, DeclarationTemplateFile f) {
            requireLayout(s);
        }

        public String render(SectionDef s, DeclarationData d) {
            return labelled(s, esc(nz(d.typeDesignation()) + " SN: " + nz(d.serialNumber())));
        }
    }

    /** The legal act and any additional legislation, legacy format "{act}, {additional}". */
    @Component
    public static class Legislation implements SectionKind {
        public String kind() {
            return "LEGISLATION";
        }

        public void check(SectionDef s, DeclarationTemplateFile f) {
            requireLayout(s);
        }

        public String render(SectionDef s, DeclarationData d) {
            return labelled(s, esc(nz(d.legalActName()) + ", " + nz(d.additionalLegislation())));
        }
    }

    @Component
    public static class Standards implements SectionKind {
        public String kind() {
            return "STANDARDS";
        }

        public void check(SectionDef s, DeclarationTemplateFile f) {
            requireLayout(s);
        }

        public String render(SectionDef s, DeclarationData d) {
            return labelled(s, esc(d.standards()));
        }
    }

    /** Prints the value of a declaration field declared by the template. */
    @Component
    public static class Field implements SectionKind {
        public String kind() {
            return "FIELD";
        }

        public void check(SectionDef s, DeclarationTemplateFile f) {
            requireLayout(s);
            if (s.field() == null) {
                throw new IllegalStateException("FIELD needs 'field'");
            }
        }

        public String render(SectionDef s, DeclarationData d) {
            return labelled(s, esc(d.fields().get(s.field())));
        }
    }

    /**
     * Additional information: the person authorised to compile the technical file (the consultancy's stamp)
     * and the signature for and on behalf of the manufacturer, signatory, place and date.
     */
    @Component
    public static class Signature implements SectionKind {
        public String kind() {
            return "SIGNATURE";
        }

        public void check(SectionDef s, DeclarationTemplateFile f) {
            if (Stream.of(s.compilerLabel(), s.signedForLabel(), s.placeDateLabel()).anyMatch(t -> t == null)) {
                throw new IllegalStateException("SIGNATURE needs compilerLabel, signedForLabel, placeDateLabel");
            }
        }

        public String render(SectionDef s, DeclarationData d) {
            String stamp = d.compilerStampDataUri() == null ? ""
                    : "<img class=\"stamp\" src=\"" + d.compilerStampDataUri() + "\"/>";
            String signature = d.signatureDataUri() == null ? ""
                    : "<img class=\"signature\" src=\"" + d.signatureDataUri() + "\"/>";
            return "<table class=\"sign\"><tr>"
                    + "<td>" + label(s) + "<p class=\"small\">" + bilingual(s.compilerLabel()) + "</p>"
                    + "<div class=\"sign-area\">" + stamp + "</div></td>"
                    + "<td><p class=\"small\">" + bilingual(s.signedForLabel()) + "</p>"
                    + "<div class=\"sign-area\">" + signature
                    + "<p class=\"value\">" + esc(d.signatoryName()) + "</p>"
                    + "<p class=\"value\">" + esc(d.signaturePlace()) + " - " + (d.issueDate() == null ? ""
                    : d.issueDate().toString()) + " </p></div>"
                    + "<p class=\"small\">" + bilingual(s.placeDateLabel()) + "</p></td>"
                    + "</tr></table>";
        }
    }

    /** All kind names, for documentation and tests. */
    public static Set<String> names() {
        return Stream.of("MANUFACTURER", "STATEMENT", "PRODUCT_NAME", "TYPE_SERIAL", "LEGISLATION", "STANDARDS",
                "FIELD", "SIGNATURE").collect(Collectors.toSet());
    }
}
