package gr.cecloud.declaration;

import gr.cecloud.declaration.DeclarationDto.Detail;
import gr.cecloud.declaration.DeclarationDto.Save;
import gr.cecloud.declaration.DeclarationService.Pdf;
import gr.cecloud.security.AccessScope;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

public final class DeclarationControllers {

    private DeclarationControllers() {
    }

    public static ResponseEntity<byte[]> pdf(Pdf pdf) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(pdf.filename()).build().toString())
                .body(pdf.bytes());
    }

    /** Administrator: download a unit's declaration PDF (legacy admin "Λήψη"). */
    @RestController
    @RequestMapping("/api/admin/units/{unitId}")
    public static class Admin {
        private final DeclarationService service;

        public Admin(DeclarationService service) {
            this.service = service;
        }

        @GetMapping("/declaration.pdf")
        public ResponseEntity<byte[]> pdf(@PathVariable long unitId) {
            return DeclarationControllers.pdf(service.pdf(unitId, AccessScope.admin()));
        }
    }

    /** Manufacturer: create, complete and print the declaration of a unit. */
    @RestController
    @RequestMapping("/api/units/{unitId}")
    public static class Tenant {
        private final DeclarationService service;

        public Tenant(DeclarationService service) {
            this.service = service;
        }

        @GetMapping("/declaration")
        public Detail get(@PathVariable long unitId) {
            return service.get(unitId, AccessScope.current());
        }

        @PostMapping("/declaration")
        public Detail create(@PathVariable long unitId) {
            return service.create(unitId, AccessScope.current());
        }

        @PutMapping("/declaration")
        public Detail update(@PathVariable long unitId, @Valid @RequestBody Save body) {
            return service.update(unitId, body, AccessScope.current());
        }

        @GetMapping("/declaration.pdf")
        public ResponseEntity<byte[]> pdf(@PathVariable long unitId) {
            return DeclarationControllers.pdf(service.pdf(unitId, AccessScope.current()));
        }
    }
}
