package gr.cecloud.product;

import gr.cecloud.common.PageDto;
import gr.cecloud.product.ProductDto.Detail;
import gr.cecloud.product.ProductDto.Filter;
import gr.cecloud.product.ProductDto.ListItem;
import gr.cecloud.product.ProductDto.Save;
import gr.cecloud.security.AccessScope;
import gr.cecloud.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

public final class ProductControllers {

    private ProductControllers() {
    }

    /** Administrator: a client's products (legacy "Μηχανήματα/προϊόντα χρήστη"). */
    @RestController
    @RequestMapping("/api/admin")
    public static class Admin {
        private final ProductService service;

        public Admin(ProductService service) {
            this.service = service;
        }

        @GetMapping("/manufacturers/{manufacturerId}/products")
        public PageDto<ListItem> list(@PathVariable long manufacturerId, @RequestParam(required = false) String q,
                                      @RequestParam(defaultValue = "0") @Min(0) int page,
                                      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
            return service.list(new Filter(manufacturerId, q), page, size);
        }

        @PostMapping("/manufacturers/{manufacturerId}/products")
        public Detail create(@PathVariable long manufacturerId, @Valid @RequestBody Save body) {
            return service.create(manufacturerId, body);
        }

        @GetMapping("/products/{id}")
        public Detail get(@PathVariable long id) {
            return service.get(id, AccessScope.admin());
        }

        @PutMapping("/products/{id}")
        public Detail update(@PathVariable long id, @Valid @RequestBody Save body) {
            return service.update(id, body);
        }

        @DeleteMapping("/products/{id}")
        public ResponseEntity<Void> delete(@PathVariable long id) {
            service.delete(id);
            return ResponseEntity.noContent().build();
        }
    }

    /** Manufacturer: own products, read-only (legacy "Τα μηχανήματά μου"). */
    @RestController
    @RequestMapping("/api/products")
    public static class Tenant {
        private final ProductService service;

        public Tenant(ProductService service) {
            this.service = service;
        }

        @GetMapping
        public PageDto<ListItem> list(@RequestParam(required = false) String q,
                                      @RequestParam(defaultValue = "0") @Min(0) int page,
                                      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
            return service.list(new Filter(CurrentUser.manufacturerId(), q), page, size);
        }

        @GetMapping("/{id}")
        public Detail get(@PathVariable long id) {
            return service.get(id, AccessScope.current());
        }
    }
}
