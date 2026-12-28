package gr.cecloud.terms;

import gr.cecloud.common.Errors;
import gr.cecloud.config.AppProperties;
import gr.cecloud.manufacturer.ManufacturerRepository;
import gr.cecloud.security.CurrentUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Terms of use. As in the legacy app the text is an HTML document at a configured address (TERMS_URL),
 * fetched by the server; it is cached for an hour. The SPA sanitises the HTML before showing it.
 */
@RestController
@RequestMapping("/api/terms")
public class TermsController {

    private static final Logger log = LoggerFactory.getLogger(TermsController.class);
    private static final Duration CACHE = Duration.ofHours(1);

    public record Terms(String html, boolean accepted) {
    }

    private final AppProperties props;
    private final ManufacturerRepository manufacturers;
    private final Clock clock;
    private final RestClient http = RestClient.builder().build();
    private volatile String cached;
    private volatile Instant cachedAt = Instant.EPOCH;

    public TermsController(AppProperties props, ManufacturerRepository manufacturers, Clock clock) {
        this.props = props;
        this.manufacturers = manufacturers;
        this.clock = clock;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public Terms terms() {
        long id = CurrentUser.manufacturerId();
        boolean accepted = manufacturers.findById(id).orElseThrow(Errors::notFound).isTermsAccepted();
        return new Terms(text(), accepted);
    }

    @PostMapping("/accept")
    @Transactional
    public ResponseEntity<Void> accept() {
        long id = CurrentUser.manufacturerId();
        if (text().isBlank()) {
            // Never record acceptance of terms the user could not read (legacy accepted an empty text).
            throw Errors.rule("terms.unavailable");
        }
        manufacturers.findById(id).orElseThrow(Errors::notFound).acceptTerms(clock.instant());
        return ResponseEntity.noContent().build();
    }

    private String text() {
        String url = props.terms() == null ? null : props.terms().url();
        if (url == null || url.isBlank()) {
            return "";
        }
        if (cached != null && cachedAt.plus(CACHE).isAfter(clock.instant())) {
            return cached;
        }
        try {
            String body = http.get().uri(url).retrieve().body(String.class);
            cached = body == null ? "" : body;
            cachedAt = clock.instant();
            return cached;
        } catch (RuntimeException e) {
            log.warn("terms could not be fetched from {}: {}", url, e.getMessage());
            return cached == null ? "" : cached;
        }
    }
}
