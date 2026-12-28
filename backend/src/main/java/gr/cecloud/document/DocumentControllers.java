package gr.cecloud.document;

import gr.cecloud.document.DocumentDto.Download;
import gr.cecloud.document.DocumentDto.Item;
import gr.cecloud.document.DocumentDto.TechnicalFile;
import gr.cecloud.security.AccessScope;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;

public final class DocumentControllers {

    private DocumentControllers() {
    }

    /**
     * Files are always sent as attachments, with nosniff and a sandbox CSP, so an uploaded HTML or SVG file can
     * never run in the application's origin.
     */
    public static ResponseEntity<InputStreamResource> attachment(Download d) {
        MediaType type;
        try {
            type = MediaType.parseMediaType(d.contentType());
        } catch (RuntimeException e) {
            type = MediaType.APPLICATION_OCTET_STREAM;
        }
        return ResponseEntity.ok()
                .contentType(type)
                .contentLength(d.size())
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(d.filename(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "sandbox; default-src 'none'")
                .body(new InputStreamResource(d.content()));
    }

    @RestController
    @RequestMapping("/api/admin")
    public static class Admin {
        private final DocumentService service;

        public Admin(DocumentService service) {
            this.service = service;
        }

        @GetMapping("/products/{productId}/documents")
        public TechnicalFile list(@PathVariable long productId) {
            return service.technicalFile(productId, AccessScope.admin());
        }

        @PostMapping(path = "/products/{productId}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
        public Item upload(@PathVariable long productId, @RequestParam String category,
                           @RequestPart("file") MultipartFile file) {
            return service.upload(productId, category, file, AccessScope.admin());
        }

        @DeleteMapping("/documents/{id}")
        public ResponseEntity<Void> delete(@PathVariable long id) {
            service.delete(id, AccessScope.admin());
            return ResponseEntity.noContent().build();
        }

        @GetMapping("/documents/{id}/content")
        public ResponseEntity<InputStreamResource> content(@PathVariable long id) {
            return attachment(service.download(id, AccessScope.admin()));
        }
    }

    @RestController
    @RequestMapping("/api")
    public static class Tenant {
        private final DocumentService service;

        public Tenant(DocumentService service) {
            this.service = service;
        }

        @GetMapping("/products/{productId}/documents")
        public TechnicalFile list(@PathVariable long productId) {
            return service.technicalFile(productId, AccessScope.current());
        }

        @PostMapping(path = "/products/{productId}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
        public Item upload(@PathVariable long productId, @RequestParam String category,
                           @RequestPart("file") MultipartFile file) {
            return service.upload(productId, category, file, AccessScope.current());
        }

        @DeleteMapping("/documents/{id}")
        public ResponseEntity<Void> delete(@PathVariable long id) {
            service.delete(id, AccessScope.current());
            return ResponseEntity.noContent().build();
        }

        @GetMapping("/documents/{id}/content")
        public ResponseEntity<InputStreamResource> content(@PathVariable long id) {
            return attachment(service.download(id, AccessScope.current()));
        }
    }
}
