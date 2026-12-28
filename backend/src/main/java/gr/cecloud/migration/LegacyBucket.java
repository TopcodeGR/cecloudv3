package gr.cecloud.migration;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Read-only access to the legacy bucket. The client is private and only get and list are ever called on
 * it, so the importer cannot write, overwrite or delete anything in the legacy bucket.
 */
final class LegacyBucket implements AutoCloseable, OldFiles {

    private final S3Client client;
    private final String bucket;

    LegacyBucket(MigrationProperties.LegacyS3 cfg) {
        this.bucket = cfg.bucket();
        this.client = S3Client.builder()
                .endpointOverride(URI.create(cfg.endpoint()))
                .region(Region.of(cfg.region()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(cfg.accessKey(), cfg.secretKey())))
                .build();
    }

    String bucket() {
        return bucket;
    }

    Optional<byte[]> read(String key) {
        return open(key).map(Content::bytes);
    }

    @Override
    public Map<String, Long> list(String prefix) {
        Map<String, Long> objects = new LinkedHashMap<>();
        client.listObjectsV2Paginator(ListObjectsV2Request.builder().bucket(bucket).prefix(prefix).build())
                .contents().forEach(o -> objects.put(o.key(), o.size()));
        return objects;
    }

    @Override
    public Optional<Content> open(String key) {
        try {
            ResponseBytes<GetObjectResponse> b = client.getObjectAsBytes(
                    GetObjectRequest.builder().bucket(bucket).key(key).build());
            return Optional.of(new Content(b.asByteArray(), b.response().contentType()));
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        }
    }

    @Override
    public void close() {
        client.close();
    }
}
