package gr.cecloud;

import gr.cecloud.support.IntegrationTest;
import gr.cecloud.support.Session;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The legacy workflows end to end: administrator prepares, client completes and prints, QR page serves. */
class WorkflowTest extends IntegrationTest {

    static final byte[] PDF = "%PDF-1.4 test".getBytes(StandardCharsets.US_ASCII);

    record Setup(Client client, Session admin, Session session, long productId, long unitId) {
    }

    Setup setup(String legalAct) {
        Session admin = admin();
        Client c = newClient(admin);
        expect(200, admin.put("/api/admin/manufacturers/" + c.manufacturerId() + "/declaration-defaults", Map.of(
                "signaturePlace", "Θεσσαλονίκη", "fields", Map.of("accreditedBody", "-",
                        "liftingMachineUsageLocation", "Εργοστάσιο", "conformityAssessmentProcedure", "Annex VI"))));
        var p = expect(200, admin.post("/api/admin/manufacturers/" + c.manufacturerId() + "/products", Map.of(
                "name", "Ανυψωτική πλατφόρμα", "legalActCode", legalAct, "standards", "EN ISO 12100:2010")));
        long productId = p.json().get("id").asLong();
        var units = expect(200, admin.post("/api/admin/products/" + productId + "/units/batch", Map.of("count", 3)));
        assertThat(units.json().size()).isEqualTo(3);
        long unitId = units.json().get(0).get("id").asLong();
        return new Setup(c, admin, session().loggedIn(c.username(), c.password()), productId, unitId);
    }

    @Test
    void administratorPreparesClientCompletesDeclaration() {
        Setup s = setup("MR_2023_1230");
        Session client = s.session();
        assertThat(expect(200, client.get("/api/products")).json().get("total").asInt()).isEqualTo(1);
        expect(200, client.put("/api/units/" + s.unitId(), Map.of("serialNumber", "AP1-0001", "typeDesignation", "AP-1")));

        var created = expect(200, client.post("/api/units/" + s.unitId() + "/declaration", null));
        assertThat(created.json().get("signaturePlace").asString()).isEqualTo("Θεσσαλονίκη");
        assertThat(created.json().get("fields").get("liftingMachineUsageLocation").asString()).isEqualTo("Εργοστάσιο");
        assertThat(created.json().get("template").get("version").asInt()).isEqualTo(1);
        assertThat(client.post("/api/units/" + s.unitId() + "/declaration", null).status()).isEqualTo(422);

        Map<String, Object> body = new HashMap<>(Map.of("issueDate", "2026-12-18", "productionDate", "2026-12-01",
                "signatoryName", "Γ. Παπαδόπουλος", "signaturePlace", "Θεσσαλονίκη",
                "fields", Map.of("accreditedBody", "-", "liftingMachineUsageLocation", "Εργοστάσιο",
                        "conformityAssessmentProcedure", "Annex VI")));
        expect(200, client.put("/api/units/" + s.unitId() + "/declaration", body));

        var pdf = expect(200, client.get("/api/units/" + s.unitId() + "/declaration.pdf"));
        assertThat(new String(pdf.body(), 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        assertThat(pdf.header("Content-Disposition")).startsWith("attachment").contains("AP1-0001");
        expect(200, s.admin().get("/api/admin/units/" + s.unitId() + "/declaration.pdf"));

        // field longer than the template allows
        body.put("fields", Map.of("liftingMachineUsageLocation", "x".repeat(1001)));
        assertThat(client.put("/api/units/" + s.unitId() + "/declaration", body).status()).isEqualTo(422);
    }

    @Test
    void machineryDirectiveDeclarationsEndWithItsRepeal() {
        Setup s = setup("MD_2006_42");
        Session client = s.session();
        expect(200, client.post("/api/units/" + s.unitId() + "/declaration", null));
        Map<String, Object> body = Map.of("issueDate", "2027-01-19", "productionDate", "2026-12-01",
                "signatoryName", "x", "signaturePlace", "y", "fields", Map.of());
        expect(200, client.put("/api/units/" + s.unitId() + "/declaration", body));
        var after = client.put("/api/units/" + s.unitId() + "/declaration", Map.of("issueDate", "2027-01-20",
                "productionDate", "2026-12-01", "signatoryName", "x", "signaturePlace", "y", "fields", Map.of()));
        assertThat(after.status()).isEqualTo(422);
        assertThat(after.json().get("code").asString()).isEqualTo("declaration.noTemplateInForce");
    }

    @Test
    void businessRules() {
        Setup s = setup("MR_2023_1230");
        Session admin = s.admin();
        String products = "/api/admin/manufacturers/" + s.client().manufacturerId() + "/products";
        assertThat(admin.post(products, Map.of("name", "Ανυψωτική πλατφόρμα", "legalActCode", "MR_2023_1230"))
                .json().get("code").asString()).isEqualTo("product.nameTaken");
        assertThat(admin.post("/api/admin/products/" + s.productId() + "/units/batch", Map.of("count", 0)).status())
                .isIn(400, 422);
        assertThat(admin.post("/api/admin/products/" + s.productId() + "/units/batch", Map.of("count", 501)).status())
                .isIn(400, 422);
        var units = expect(200, s.session().get("/api/products/" + s.productId() + "/units"));
        long second = units.json().get("items") != null ? units.json().get("items").get(1).get("id").asLong()
                : units.json().get(1).get("id").asLong();
        expect(200, s.session().put("/api/units/" + s.unitId(), Map.of("serialNumber", "SN-1", "typeDesignation", "T")));
        assertThat(s.session().put("/api/units/" + second, Map.of("serialNumber", "SN-1", "typeDesignation", "T"))
                .json().get("code").asString()).isEqualTo("unit.serialTaken");
    }

    @Test
    void technicalFileCategoriesDecideWhoMayChange() {
        Setup s = setup("MR_2023_1230");
        String adminDocs = "/api/admin/products/" + s.productId() + "/documents";
        var manual = expect(200, s.admin().upload(adminDocs + "?category=USAGE_MANUALS", "manual.pdf",
                "application/pdf", PDF));
        long manualId = manual.json().get("id").asLong();
        Session client = s.session();
        String docs = "/api/products/" + s.productId() + "/documents";
        assertThat(client.upload(docs + "?category=RISK_ASSESSMENT_STUDY", "r.pdf", "application/pdf", PDF)
                .json().get("code").asString()).isEqualTo("document.categoryNotAllowed");
        expect(200, client.upload(docs + "?category=PHOTOS", "photo.pdf", "application/pdf", PDF));
        assertThat(client.delete("/api/documents/" + manualId).status()).isEqualTo(422);

        var file = expect(200, client.get(docs));
        assertThat(file.json().get("documents").size()).isEqualTo(2);
        assertThat(file.json().get("categories").size()).isEqualTo(28);

        var download = expect(200, client.get("/api/documents/" + manualId + "/content"));
        assertThat(download.body()).isEqualTo(PDF);
        assertThat(download.header("Content-Disposition")).startsWith("attachment");
        assertThat(download.header("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(download.header("Content-Security-Policy")).contains("sandbox");

        var tooBig = client.upload(docs + "?category=PHOTOS", "big.pdf", "application/pdf", new byte[2 * 1024 * 1024]);
        assertThat(tooBig.status()).isIn(413, 422);
    }

    @Test
    void tenantsNeverSeeEachOther() {
        Setup a = setup("MR_2023_1230");
        Setup b = setup("MR_2023_1230");
        expect(200, b.admin().upload("/api/admin/products/" + b.productId() + "/documents?category=USAGE_MANUALS",
                "m.pdf", "application/pdf", PDF));
        expect(200, b.session().post("/api/units/" + b.unitId() + "/declaration", null));
        long docB = jdbc.sql("select id from technical_document where product_id = ?").param(b.productId())
                .query(Long.class).single();
        Session ca = a.session();
        assertThat(ca.get("/api/products/" + b.productId()).status()).isEqualTo(404);
        assertThat(ca.get("/api/products/" + b.productId() + "/units").status()).isEqualTo(404);
        assertThat(ca.get("/api/units/" + b.unitId() + "/declaration").status()).isEqualTo(404);
        assertThat(ca.get("/api/units/" + b.unitId() + "/declaration.pdf").status()).isEqualTo(404);
        assertThat(ca.put("/api/units/" + b.unitId(), Map.of("serialNumber", "x", "typeDesignation", "y")).status())
                .isEqualTo(404);
        assertThat(ca.get("/api/documents/" + docB + "/content").status()).isEqualTo(404);
        assertThat(ca.delete("/api/documents/" + docB).status()).isEqualTo(404);
        assertThat(ca.upload("/api/products/" + b.productId() + "/documents?category=PHOTOS", "p.pdf",
                "application/pdf", PDF).status()).isEqualTo(404);
        assertThat(ca.get("/api/products").json().get("total").asInt()).isEqualTo(1);
    }

    @Test
    void publicPageAndLegacyQrEndpointsCheckTheWholeChain() {
        Setup s = setup("MR_2023_1230");
        expect(200, s.admin().upload("/api/admin/products/" + s.productId() + "/documents?category=USAGE_MANUALS",
                "manual.pdf", "application/pdf", PDF));
        expect(200, s.admin().upload("/api/admin/products/" + s.productId() + "/documents?category=RISK_ASSESSMENT_STUDY",
                "secret.pdf", "application/pdf", PDF));
        Session anon = session();
        String pub = s.client().publicId();
        String legacy = "/api/external/users/" + pub + "/machines/" + s.productId();

        assertThat(anon.get(legacy + "/serial-numbers/" + s.unitId() + "/doc").text()).isEqualTo("false");
        expect(200, s.session().post("/api/units/" + s.unitId() + "/declaration", null));
        assertThat(anon.get(legacy + "/serial-numbers/" + s.unitId() + "/doc").text()).isEqualTo("true");

        var files = expect(200, anon.get(legacy)).json();
        assertThat(files.get("usageManual").size()).isEqualTo(1);
        assertThat(files.get("labelsAndSigns").size()).isZero();
        assertThat(files.get("otherA").size()).isZero();
        assertThat(files.get("otherB").size()).isZero();
        assertThat(files.toString()).doesNotContain("secret.pdf");
        var manual = files.get("usageManual").get(0);
        assertThat(manual.get("fileName").asString()).isEqualTo("manual.pdf");
        assertThat(manual.get("subType").asString()).isEqualTo("USAGE_MANUALS");
        assertThat(expect(200, anon.get(manual.get("url").asString())).body()).isEqualTo(PDF);

        var pdf = expect(200, anon.get(legacy + "/serial-numbers/" + s.unitId() + "/doc/pdf"));
        assertThat(pdf.header("Content-Type")).startsWith("application/pdf");
        assertThat(pdf.header("Content-Disposition")).startsWith("inline");

        // the new page API: same rules
        var page = expect(200, anon.get("/api/public/units/" + pub + "/" + s.productId() + "/" + s.unitId())).json();
        assertThat(page.get("hasDeclaration").asBoolean()).isTrue();
        assertThat(page.get("groups").size()).isEqualTo(1);

        // a wrong link in the chain is "not found", whatever the other ids
        String other = "00000000-0000-0000-0000-000000000000";
        Setup t = setup("MR_2023_1230");
        assertThat(anon.get("/api/external/users/" + other + "/machines/" + s.productId()).status()).isEqualTo(404);
        assertThat(anon.get(legacy + "/serial-numbers/" + t.unitId() + "/doc/pdf").status()).isEqualTo(404);
        assertThat(anon.get("/api/external/users/" + pub + "/machines/" + t.productId()).status()).isEqualTo(404);
        long secret = jdbc.sql("select id from technical_document where original_filename = 'secret.pdf' and product_id = ?")
                .param(s.productId()).query(Long.class).single();
        assertThat(anon.get(legacy + "/files/" + secret).status()).isEqualTo(404);
    }

    @Test
    void qrCodeEncodesTheLegacyPublicAddress() throws Exception {
        Setup s = setup("MR_2023_1230");
        var qr = expect(200, s.admin().get("/api/admin/units/" + s.unitId() + "/qr.png"));
        assertThat(qr.header("Content-Type")).isEqualTo("image/png");
        var image = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(qr.body()));
        var bitmap = new com.google.zxing.BinaryBitmap(new com.google.zxing.common.HybridBinarizer(
                new com.google.zxing.client.j2se.BufferedImageLuminanceSource(image)));
        String text = new com.google.zxing.qrcode.QRCodeReader().decode(bitmap).getText();
        assertThat(text).isEqualTo("https://cecloud.test/public-ui/users/" + s.client().publicId() + "/machines/"
                + s.productId() + "/serial-numbers/" + s.unitId());
    }
}
