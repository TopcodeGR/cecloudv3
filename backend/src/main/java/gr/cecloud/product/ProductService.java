package gr.cecloud.product;

import gr.cecloud.common.Errors;
import gr.cecloud.common.PageDto;
import gr.cecloud.legalact.LegalAct;
import gr.cecloud.legalact.LegalActRepository;
import gr.cecloud.manufacturer.ManufacturerRepository;
import gr.cecloud.product.ProductDto.Detail;
import gr.cecloud.product.ProductDto.Filter;
import gr.cecloud.product.ProductDto.LegalActRef;
import gr.cecloud.product.ProductDto.ListItem;
import gr.cecloud.product.ProductDto.Save;
import gr.cecloud.security.AccessScope;
import gr.cecloud.storage.TransactionalBlobs;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@Transactional
public class ProductService {

    private final ProductRepository products;
    private final LegalActRepository legalActs;
    private final ManufacturerRepository manufacturers;
    private final JdbcClient jdbc;
    private final TransactionalBlobs blobs;

    public ProductService(ProductRepository products, LegalActRepository legalActs,
                          ManufacturerRepository manufacturers, JdbcClient jdbc, TransactionalBlobs blobs) {
        this.products = products;
        this.legalActs = legalActs;
        this.manufacturers = manufacturers;
        this.jdbc = jdbc;
        this.blobs = blobs;
    }

    /** Loads a product the scope may see, or 404. Used by every feature that hangs off a product. */
    public Product load(long id, AccessScope scope) {
        return (scope.isAdmin() ? products.findById(id) : products.findByIdAndManufacturerId(id, scope.manufacturerId()))
                .orElseThrow(Errors::notFound);
    }

    @Transactional(readOnly = true)
    public PageDto<ListItem> list(Filter filter, int page, int size) {
        Page<Product> result = products.findAll(spec(filter),
                PageRequest.of(page, size, Sort.by(Sort.Order.asc("name").ignoreCase(), Sort.Order.asc("id"))));
        Map<Long, long[]> counts = counts(result.getContent().stream().map(Product::getId).toList());
        return PageDto.of(result, p -> {
            long[] c = counts.getOrDefault(p.getId(), new long[2]);
            return new ListItem(p.getId(), p.getName(), LegalActRef.of(p.getLegalAct()), p.getStandards(), c[0], c[1],
                    p.getLegacyId() != null);
        });
    }

    static Specification<Product> spec(Filter f) {
        return (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(root.get("manufacturerId"), f.manufacturerId()));
            if (f.q() != null && !f.q().isBlank()) {
                String like = "%" + f.q().trim().toLowerCase(Locale.ROOT) + "%";
                where.add(cb.or(cb.like(cb.lower(root.get("name")), like),
                        cb.like(cb.lower(root.get("standards")), like)));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }

    private Map<Long, long[]> counts(List<Long> ids) {
        Map<Long, long[]> map = new HashMap<>();
        if (ids.isEmpty()) {
            return map;
        }
        jdbc.sql("""
                select p.id,
                       (select count(*) from product_unit u where u.product_id = p.id) as units,
                       (select count(*) from technical_document d where d.product_id = p.id) as docs
                  from product p where p.id in (:ids)""")
                .param("ids", ids)
                .query((rs, i) -> map.put(rs.getLong(1), new long[]{rs.getLong(2), rs.getLong(3)}))
                .list();
        return map;
    }

    @Transactional(readOnly = true)
    public Detail get(long id, AccessScope scope) {
        return detail(load(id, scope));
    }

    public Detail create(long manufacturerId, Save body) {
        manufacturers.findById(manufacturerId).orElseThrow(Errors::notFound);
        String name = body.name().trim();
        if (products.existsByManufacturerIdAndName(manufacturerId, name)) {
            throw Errors.rule("product.nameTaken");
        }
        Product p = products.save(new Product(manufacturerId, name, legalAct(body.legalActCode()),
                trimToEmpty(body.standards()), trimToNull(body.additionalLegislation())));
        return detail(p);
    }

    public Detail update(long id, Save body) {
        Product p = load(id, AccessScope.admin());
        String name = body.name().trim();
        if (products.existsByManufacturerIdAndNameAndIdNot(p.getManufacturerId(), name, id)) {
            throw Errors.rule("product.nameTaken");
        }
        p.update(name, legalAct(body.legalActCode()), trimToEmpty(body.standards()),
                trimToNull(body.additionalLegislation()));
        return detail(p);
    }

    /** Deletes a product with its units, declarations and documents; stored files go after the commit. */
    public void delete(long id) {
        Product p = load(id, AccessScope.admin());
        List<String> keys = jdbc.sql("select storage_key from technical_document where product_id = :id")
                .param("id", id).query(String.class).list();
        products.delete(p);
        blobs.deleteAfterCommit(keys);
    }

    private LegalAct legalAct(String code) {
        return legalActs.findByCode(code).orElseThrow(() -> Errors.rule("error.validation"));
    }

    private Detail detail(Product p) {
        String manufacturerName = manufacturers.findById(p.getManufacturerId()).map(m -> m.getBusinessName())
                .orElse(null);
        return new Detail(p.getId(), p.getManufacturerId(), manufacturerName, p.getName(),
                LegalActRef.of(p.getLegalAct()), p.getStandards(), p.getAdditionalLegislation(), p.getLegacyId() != null);
    }

    private static String trimToEmpty(String s) {
        return s == null ? "" : s.trim();
    }

    private static String trimToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
