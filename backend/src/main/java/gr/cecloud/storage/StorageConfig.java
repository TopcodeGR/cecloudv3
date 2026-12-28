package gr.cecloud.storage;

import gr.cecloud.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.ObjectCannedACL;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;

/** {@code app.storage.type}: {@code filesystem} (dev, tests) or {@code s3} (production). */
@Configuration
public class StorageConfig {

    private static final Logger log = LoggerFactory.getLogger(StorageConfig.class);

    @Bean
    BlobStorage blobStorage(AppProperties props) {
        var storage = props.storage();
        if ("s3".equals(storage.type())) {
            var s3 = storage.s3();
            S3Client client = S3Client.builder()
                    .endpointOverride(URI.create(s3.endpoint()))
                    .region(Region.of(s3.region()))
                    .credentialsProvider(StaticCredentialsProvider.create(
                            AwsBasicCredentials.create(s3.accessKey(), s3.secretKey())))
                    .build();
            log.info("storage: s3 bucket {} at {}", s3.bucket(), s3.endpoint());
            return new S3BlobStorage(client, s3.bucket());
        }
        Path root = Path.of(storage.fsRoot()).toAbsolutePath().normalize();
        log.info("storage: filesystem {}", root);
        return new FileSystemBlobStorage(root);
    }

    /** Objects are written PRIVATE; they are only ever streamed through the application. */
    record S3BlobStorage(S3Client client, String bucket) implements BlobStorage {
        public void put(String key, InputStream content, long size, String contentType) {
            client.putObject(PutObjectRequest.builder().bucket(bucket).key(key).contentType(contentType)
                    .acl(ObjectCannedACL.PRIVATE).build(), RequestBody.fromInputStream(content, size));
        }

        public Optional<InputStream> get(String key) {
            try {
                return Optional.of(client.getObject(GetObjectRequest.builder().bucket(bucket).key(key).build()));
            } catch (NoSuchKeyException e) {
                return Optional.empty();
            }
        }

        public void delete(String key) {
            client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
        }

        public boolean exists(String key) {
            try {
                client.headObject(HeadObjectRequest.builder().bucket(bucket).key(key).build());
                return true;
            } catch (NoSuchKeyException e) {
                return false;
            } catch (software.amazon.awssdk.services.s3.model.S3Exception e) {
                if (e.statusCode() == 404) {
                    return false;
                }
                throw e;
            }
        }
    }

    record FileSystemBlobStorage(Path root) implements BlobStorage {
        private Path resolve(String key) {
            Path p = root.resolve(key).normalize();
            if (!p.startsWith(root)) {
                throw new IllegalArgumentException("invalid storage key");
            }
            return p;
        }

        public void put(String key, InputStream content, long size, String contentType) {
            try {
                Path p = resolve(key);
                Files.createDirectories(p.getParent());
                Files.copy(content, p, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        public Optional<InputStream> get(String key) {
            try {
                Path p = resolve(key);
                return Files.isRegularFile(p) ? Optional.of(Files.newInputStream(p)) : Optional.empty();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        public void delete(String key) {
            try {
                Files.deleteIfExists(resolve(key));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        public boolean exists(String key) {
            return Files.isRegularFile(resolve(key));
        }
    }
}
