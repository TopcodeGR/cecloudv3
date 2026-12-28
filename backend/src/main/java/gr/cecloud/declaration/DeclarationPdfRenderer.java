package gr.cecloud.declaration;

import com.openhtmltopdf.pdfboxout.PdfBoxRenderer;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import gr.cecloud.rules.DeclarationData;
import gr.cecloud.rules.RuleFiles.DeclarationTemplateFile;
import gr.cecloud.rules.RuleFiles.SectionDef;
import gr.cecloud.rules.SectionKind;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static gr.cecloud.declaration.SectionKinds.bilingual;

/**
 * Renders a declaration as an A4 PDF in-process (openhtmltopdf, no browser): a template version's sections,
 * each rendered by its {@link SectionKind}, inside the legacy page frame (logo band, title rule, footer band
 * with the "quality certified" strip and, when the template says so, the CE marking). A declaration that does
 * not fit on one page is laid out again with tighter spacing, see {@link Density}.
 */
@Component
public class DeclarationPdfRenderer {

    /** How tightly the page is set: spacing and empty box space in percent of the legacy layout, text size in px. */
    record Density(int spacing, int fontSize) {
        String px(double legacyPx) {
            return Math.round(legacyPx * spacing / 100) + "px";
        }
    }

    /** Tried in order until the declaration fits on one page; text never gets smaller than 10px (7.5pt). */
    private static final List<Density> DENSITIES = List.of(new Density(100, 12), new Density(80, 12),
            new Density(60, 12), new Density(45, 12), new Density(30, 12), new Density(30, 11), new Density(30, 10));

    private final Map<String, SectionKind> kinds;
    private final byte[] regular;
    private final byte[] bold;
    private final String qualityFooter;
    private final String ceMark;

    public DeclarationPdfRenderer(List<SectionKind> kinds) {
        this.kinds = kinds.stream().collect(Collectors.toMap(SectionKind::kind, k -> k));
        this.regular = classpath("fonts/Roboto-Regular.ttf");
        this.bold = classpath("fonts/Roboto-Bold.ttf");
        this.qualityFooter = dataUri("image/png", classpath("declaration-assets/quality-footer.png"));
        this.ceMark = dataUri("image/png", classpath("declaration-assets/ce-mark.png"));
    }

    public byte[] render(DeclarationTemplateFile template, DeclarationData data) {
        for (Density density : DENSITIES) {
            byte[] pdf = pdf(xhtml(template, data, density), true);
            if (pdf != null) {
                return pdf;
            }
        }
        // the text really needs more than one page: no reason to squeeze it
        return pdf(xhtml(template, data, DENSITIES.getFirst()), false);
    }

    /** The PDF, or null when it must be one page and is longer. */
    private byte[] pdf(String xhtml, boolean onePage) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.useFastMode();
            builder.useFont(() -> new java.io.ByteArrayInputStream(regular), "Roboto", 400,
                    PdfRendererBuilder.FontStyle.NORMAL, true);
            builder.useFont(() -> new java.io.ByteArrayInputStream(bold), "Roboto", 700,
                    PdfRendererBuilder.FontStyle.NORMAL, true);
            builder.withHtmlContent(xhtml, null);
            builder.toStream(out);
            try (PdfBoxRenderer renderer = builder.buildPdfRenderer()) {
                renderer.layout();
                if (onePage && renderer.getRootBox().getLayer().getPages().size() > 1) {
                    return null;
                }
                renderer.createPDF();
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private String xhtml(DeclarationTemplateFile template, DeclarationData data, Density density) {
        StringBuilder body = new StringBuilder();
        for (SectionDef s : template.sections()) {
            body.append(kinds.get(s.kind()).render(s, data));
        }
        String boxHeights = template.sections().stream().map(SectionDef::box)
                .filter(b -> b != null && b.endsWith("px")).distinct()
                .map(b -> ".box.h" + b + " { min-height: "
                        + density.px(Integer.parseInt(b.substring(0, b.length() - 2))) + "; }")
                .collect(Collectors.joining("\n"));
        String logo = data.logoDataUri() == null ? "" : "<img class=\"logo\" src=\"" + data.logoDataUri() + "\"/>";
        String ce = template.ceMark() ? "<img class=\"ce\" src=\"" + ceMark + "\"/>" : "";
        return """
                <!DOCTYPE html>
                <html lang="el"><head><meta charset="utf-8"/><title>%s</title><style>
                @page { size: A4; margin: 10mm 0 30mm 0; @bottom-left { content: element(footer); width: 210mm; } }
                @page :first { margin-top: 0; }
                * { font-family: 'Roboto', sans-serif; }
                body { margin: 0; padding: 0; font-size: %s; }
                p { margin: 1.6px; }
                .band { background: #B8CCD9; height: 112px; padding: 16px; box-sizing: border-box; }
                .logo { width: 12rem; height: 5rem; }
                .title { margin: %s 32px 0 0; width: 100%%; }
                .title td.rule { border-bottom: 4px solid #B8CCD9; }
                .title p { font-weight: bold; font-size: 24px; }
                .content { margin: %s 32px 0 32px; }
                .stacked { margin-top: %s; }
                table.inline { width: 100%%; border-collapse: collapse; margin-top: %s; }
                td.inline-label { width: 1%%; white-space: nowrap; padding-right: 16px; vertical-align: middle; }
                .label { font-size: %s; }
                .box { background: #D9DADA; padding: %s 8px; }
                %s
                .box.line { min-height: 1rem; }
                table.sign { width: 100%%; border-collapse: collapse; margin-top: %s; page-break-inside: avoid; }
                table.sign tr { page-break-inside: avoid; }
                table.sign td { width: 50%%; vertical-align: top; padding-right: 16px; }
                .small { font-size: 8px; }
                .sign-area { height: 128px; }
                .stamp, .signature { width: 12rem; height: 6rem; }
                .footer { position: running(footer); width: 210mm; height: 112px; background: #B8CCD9; }
                .footer td { padding: 0; vertical-align: middle; }
                /* legacy drew both images 112px high, which is wider than A4 (730 + 158 > 794px) and clipped the
                   CE mark; the quality strip is scaled down so both fit */
                .footer img.quality { height: 96px; }
                .footer img.ce { height: 112px; }
                </style></head><body>
                <div class="footer"><table style="width:210mm;border-collapse:collapse"><tr>
                <td><img class="quality" src="%s"/></td><td style="text-align:right">%s</td></tr></table></div>
                <div class="band">%s</div>
                <table class="title"><tr><td class="rule">&#160;</td><td style="width:1%%;white-space:nowrap;padding-left:16px"><p>%s</p></td></tr></table>
                <div class="content">%s</div>
                </body></html>
                """.formatted(SectionKinds.esc(template.title().en()), density.fontSize() + "px", density.px(16),
                density.px(8), density.px(12), density.px(12), density.fontSize() + "px", density.px(8), boxHeights,
                density.px(12), qualityFooter, ce, logo,
                bilingual(template.title()), body);
    }

    public static String dataUri(String contentType, byte[] bytes) {
        return "data:" + contentType + ";base64," + Base64.getEncoder().encodeToString(bytes);
    }

    static byte[] classpath(String path) {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("missing classpath resource " + path, e);
        }
    }
}
