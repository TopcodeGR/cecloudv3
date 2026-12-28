package gr.cecloud.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.InputStream;
import java.util.Collection;

/**
 * Keeps object storage in step with the database transaction: a new object is removed again if the
 * transaction rolls back, and objects are deleted only after the deleting transaction commits.
 */
@Component
public class TransactionalBlobs {

    private static final Logger log = LoggerFactory.getLogger(TransactionalBlobs.class);

    private final BlobStorage storage;

    public TransactionalBlobs(BlobStorage storage) {
        this.storage = storage;
    }

    public void put(String key, InputStream content, long size, String contentType) {
        storage.put(key, content, size, contentType);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) {
                        quietDelete(key);
                    }
                }
            });
        }
    }

    public void deleteAfterCommit(Collection<String> keys) {
        if (keys.isEmpty()) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            keys.forEach(this::quietDelete);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                keys.forEach(TransactionalBlobs.this::quietDelete);
            }
        });
    }

    public void deleteAfterCommit(String key) {
        if (key != null) {
            deleteAfterCommit(java.util.List.of(key));
        }
    }

    private void quietDelete(String key) {
        try {
            storage.delete(key);
        } catch (RuntimeException e) {
            log.warn("could not delete stored object {}: {}", key, e.getMessage());
        }
    }
}
