package gr.cecloud.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * Application settings. Secrets come from environment variables (see application.yml).
 *
 * @param publicBaseUrl  absolute origin used in QR codes, e.g. https://v2.cecloud.gr (legacy "deployment-url")
 * @param bootstrapAdmin first administrator, created only when no administrator exists
 * @param files          technical-file upload limits
 * @param storage        where uploaded files live
 * @param terms          where the terms of use are read from
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        String publicBaseUrl,
        BootstrapAdmin bootstrapAdmin,
        Files files,
        Storage storage,
        Terms terms) {

    public record BootstrapAdmin(String username, String password) {
    }

    public record Files(DataSize maxSize, DataSize maxImageSize) {
    }

    /**
     * @param type   {@code filesystem} (dev, tests) or {@code s3} (production: DigitalOcean Spaces or any S3 API)
     * @param fsRoot root folder for the filesystem store
     */
    public record Storage(String type, String fsRoot, S3 s3) {
    }

    public record S3(String endpoint, String region, String bucket, String accessKey, String secretKey) {
    }

    /** @param url the legacy terms document (HTML), fetched by the server and cached */
    public record Terms(String url) {
    }
}
