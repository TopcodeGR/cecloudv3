package gr.cecloud.migration;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Administrator: import of old data (the same importers as scripts/migrate-v2.sh and scripts/migrate-old.sh). */
@RestController
@RequestMapping("/api/admin/migration")
public class MigrationController {

    /** @param dryRun report only, save nothing; required, so that an import is never started by omission */
    public record Start(@NotNull MigrationService.Source source, @NotNull Boolean dryRun) {
    }

    private final MigrationService service;

    MigrationController(MigrationService service) {
        this.service = service;
    }

    @GetMapping
    public MigrationService.Status status() {
        return service.status();
    }

    /** Starts in the background; the caller follows it with {@link #status()}. */
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public MigrationService.Status start(@Valid @RequestBody Start body) {
        return service.start(body.source(), body.dryRun());
    }
}
