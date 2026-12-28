package gr.cecloud.migration;

import java.util.Map;
import java.util.Optional;

/** Read-only view of the bucket the old application stored its files in. */
public interface OldFiles {

    record Content(byte[] bytes, String contentType) {
    }

    /** Key and size of every object under a prefix. */
    Map<String, Long> list(String prefix);

    Optional<Content> open(String key);
}
