package gr.cecloud.unit;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import gr.cecloud.common.Errors;
import gr.cecloud.config.AppProperties;
import gr.cecloud.manufacturer.ManufacturerRepository;
import gr.cecloud.product.Product;
import gr.cecloud.product.ProductService;
import gr.cecloud.security.AccessScope;
import gr.cecloud.unit.UnitDto.Row;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@Transactional
public class UnitService {

    /** Upper bound for one batch reservation (the legacy dialog had no limit). */
    public static final int MAX_BATCH = 500;

    private final ProductUnitRepository units;
    private final ProductService products;
    private final ManufacturerRepository manufacturers;
    private final JdbcClient jdbc;
    private final AppProperties props;

    public UnitService(ProductUnitRepository units, ProductService products, ManufacturerRepository manufacturers,
                       JdbcClient jdbc, AppProperties props) {
        this.units = units;
        this.products = products;
        this.manufacturers = manufacturers;
        this.jdbc = jdbc;
        this.props = props;
    }

    /** Loads a unit whose product the scope may see, or 404. */
    public ProductUnit load(long unitId, AccessScope scope) {
        ProductUnit u = units.findById(unitId).orElseThrow(Errors::notFound);
        products.load(u.getProductId(), scope);
        return u;
    }

    @Transactional(readOnly = true)
    public List<Row> list(long productId, AccessScope scope) {
        products.load(productId, scope);
        Map<Long, LocalDate> issued = new HashMap<>();
        jdbc.sql("""
                select d.unit_id, d.issue_date from declaration d join product_unit u on u.id = d.unit_id
                 where u.product_id = :p""").param("p", productId)
                .query((rs, i) -> issued.put(rs.getLong(1), rs.getObject(2, LocalDate.class))).list();
        return units.findByProductIdOrderById(productId).stream()
                .map(u -> new Row(u.getId(), u.getSerialNumber(), u.getTypeDesignation(), issued.containsKey(u.getId()),
                        issued.get(u.getId()), u.getLegacyId() != null))
                .toList();
    }

    /**
     * Reserves {@code count} new units. As in the legacy app the serial number and the type designation both
     * start as the unit's id; the manufacturer edits them afterwards.
     */
    public List<Row> reserve(long productId, int count) {
        products.load(productId, AccessScope.admin());
        if (count < 1 || count > MAX_BATCH) {
            throw Errors.rule("unit.batchSize", MAX_BATCH);
        }
        List<Row> created = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ProductUnit u = units.saveAndFlush(new ProductUnit(productId, "pending-" + java.util.UUID.randomUUID()));
            String id = String.valueOf(u.getId());
            u.update(id, id);
            created.add(new Row(u.getId(), id, id, false, null, false));
        }
        return created;
    }

    public Row update(long unitId, UnitDto.Save body, AccessScope scope) {
        ProductUnit u = load(unitId, scope);
        String serial = body.serialNumber().trim();
        if (units.existsByProductIdAndSerialNumberAndIdNot(u.getProductId(), serial, unitId)) {
            throw Errors.rule("unit.serialTaken");
        }
        String type = body.typeDesignation() == null || body.typeDesignation().isBlank() ? null
                : body.typeDesignation().trim();
        u.update(serial, type);
        LocalDate issue = jdbc.sql("select issue_date from declaration where unit_id = :u").param("u", unitId)
                .query(LocalDate.class).optional().orElse(null);
        return new Row(u.getId(), u.getSerialNumber(), u.getTypeDesignation(), issue != null, issue,
                u.getLegacyId() != null);
    }

    /** Deletes a unit and its declaration (administrator). */
    public void delete(long unitId) {
        units.delete(load(unitId, AccessScope.admin()));
    }

    /**
     * The address printed as QR code on the machine plate. Same shape as the legacy public-ui URL, so codes
     * printed by the legacy app keep working.
     */
    @Transactional(readOnly = true)
    public String publicUrl(long unitId, AccessScope scope) {
        ProductUnit u = load(unitId, scope);
        Product p = products.load(u.getProductId(), scope);
        var m = manufacturers.findById(p.getManufacturerId()).orElseThrow(Errors::notFound);
        String base = props.publicBaseUrl().replaceAll("/+$", "");
        return base + "/public-ui/users/" + m.getPublicId() + "/machines/" + p.getId() + "/serial-numbers/" + u.getId();
    }

    /** 500×500 PNG, low error correction (legacy settings). */
    public byte[] qrPng(long unitId, AccessScope scope) {
        String url = publicUrl(unitId, scope);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            var matrix = new QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 500, 500,
                    Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.L));
            MatrixToImageWriter.writeToStream(matrix, "PNG", out);
            return out.toByteArray();
        } catch (WriterException e) {
            throw new IllegalStateException(e);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
