package gr.cecloud.declaration;

import gr.cecloud.rules.DeclarationData;
import gr.cecloud.rules.RuleFiles.DeclarationTemplateFile;
import gr.cecloud.rules.RuleFiles.FieldDef;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/** A declaration is one A4 page, signature and footer included, unless its text really needs more. */
class DeclarationPdfRendererTest {

    private final DeclarationPdfRenderer renderer = new DeclarationPdfRenderer(List.of(
            new SectionKinds.Manufacturer(), new SectionKinds.Statement(), new SectionKinds.ProductName(),
            new SectionKinds.TypeSerial(), new SectionKinds.Legislation(), new SectionKinds.Standards(),
            new SectionKinds.Field(), new SectionKinds.Signature()));

    @ParameterizedTest
    @ValueSource(strings = {"EMC_2014_30", "GPSR_2023_988", "LVD_2014_35", "MD_2006_42", "MR_2023_1230",
            "MR_2023_1230_DOI", "PPWR_2025_40", "RED_2014_53", "ROHS_2011_65", "TSD_2009_48"})
    void fitsOnOnePage(String act) throws Exception {
        for (int standards : new int[]{3, 8}) {
            try (PDDocument pdf = Loader.loadPDF(render(act, standards))) {
                assertThat(pdf.getNumberOfPages()).as("%s with %d standards", act, standards).isEqualTo(1);
                assertThat(new PDFTextStripper().getText(pdf)).contains("Γ. Παπαδόπουλος", "2026-12-19");
            }
        }
    }

    @Test
    void textLongerThanAPageContinuesOnTheNext() throws Exception {
        try (PDDocument pdf = Loader.loadPDF(render("MD_2006_42", 90))) {
            assertThat(pdf.getNumberOfPages()).isGreaterThan(1);
            String text = new PDFTextStripper().getText(pdf);
            assertThat(text.split("EN ISO 12100:2010", -1)).hasSize(91);
            assertThat(text).contains("Γ. Παπαδόπουλος");
        }
    }

    private byte[] render(String act, int standards) throws Exception {
        DeclarationTemplateFile template;
        try (var in = new ClassPathResource("rules/declarations/" + act + ".v1.json").getInputStream()) {
            template = JsonMapper.builder().build().readValue(in, DeclarationTemplateFile.class);
        }
        String image = DeclarationPdfRenderer.dataUri("image/png",
                DeclarationPdfRenderer.classpath("declaration-assets/compiler-stamp.png"));
        var fields = template.fields().stream().collect(Collectors.toMap(FieldDef::code,
                f -> "Εσωτερικός έλεγχος της παραγωγής (Παράρτημα VI)"));
        return renderer.render(template, new DeclarationData("Μηχανουργική Α.Ε.", "Οδός Δοκιμής", "1",
                "Θεσσαλονίκη", "54627", "Ανυψωτική πλατφόρμα ΑΠ-1", act, "LVD 2014/35/EU, EMC 2014/30/EU",
                "EN ISO 12100:2010\n".repeat(standards).strip(), "AP-1", "AP1-2026-0001",
                LocalDate.of(2026, 12, 19), "Γ. Παπαδόπουλος", "Θεσσαλονίκη", fields, image, image, image));
    }
}
