package gr.cecloud.storage;

import java.io.InputStream;
import java.util.Optional;

/**
 * Private object storage for uploaded files. Nothing stored here is publicly readable: every download goes
 * through an authorised endpoint (legacy stored everything PUBLIC_READ: bug B1).
 */
public interface BlobStorage {

    void put(String key, InputStream content, long size, String contentType);

    /** The stored bytes, or empty when the object does not exist (e.g. migrated metadata without the file). */
    Optional<InputStream> get(String key);

    void delete(String key);

    boolean exists(String key);
}
