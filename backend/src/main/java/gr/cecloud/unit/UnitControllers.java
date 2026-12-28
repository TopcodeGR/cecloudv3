package gr.cecloud.unit;

import gr.cecloud.security.AccessScope;
import gr.cecloud.unit.UnitDto.Row;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

public final class UnitControllers {

    private UnitControllers() {
    }

    static ResponseEntity<byte[]> png(byte[] bytes, long unitId) {
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("qr-" + unitId + ".png").build().toString())
                .body(bytes);
    }

    /** Administrator: reserve, delete, QR code (legacy "Διαχείριση δηλώσεων συμμόρφωσης"). */
    @RestController
    @RequestMapping("/api/admin")
    public static class Admin {
        private final UnitService service;

        public Admin(UnitService service) {
            this.service = service;
        }

        @GetMapping("/products/{productId}/units")
        public List<Row> list(@PathVariable long productId) {
            return service.list(productId, AccessScope.admin());
        }

        @PostMapping("/products/{productId}/units/batch")
        public List<Row> reserve(@PathVariable long productId, @Valid @RequestBody UnitDto.Batch body) {
            return service.reserve(productId, body.count());
        }

        @DeleteMapping("/units/{id}")
        public ResponseEntity<Void> delete(@PathVariable long id) {
            service.delete(id);
            return ResponseEntity.noContent().build();
        }

        @GetMapping("/units/{id}/qr.png")
        public ResponseEntity<byte[]> qr(@PathVariable long id) {
            return png(service.qrPng(id, AccessScope.admin()), id);
        }
    }

    /** Manufacturer: own units; edit type and serial number. */
    @RestController
    @RequestMapping("/api")
    public static class Tenant {
        private final UnitService service;

        public Tenant(UnitService service) {
            this.service = service;
        }

        @GetMapping("/products/{productId}/units")
        public List<Row> list(@PathVariable long productId) {
            return service.list(productId, AccessScope.current());
        }

        @PutMapping("/units/{id}")
        public Row update(@PathVariable long id, @Valid @RequestBody UnitDto.Save body) {
            return service.update(id, body, AccessScope.current());
        }
    }
}
