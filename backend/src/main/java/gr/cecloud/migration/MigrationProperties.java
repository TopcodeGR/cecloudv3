package gr.cecloud.migration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Repeatable import of CE Cloud v2: from the admin app, or with profile {@code migration} (scripts/migrate-v2.sh).
 *
 * @param sourceUrl            the legacy database, live or a restored copy (only read): a JDBC URL, or
 *                             postgresql://user:password@host:port/database
 * @param legacyS3             the legacy bucket: only ever read (GET/HEAD)
 * @param copyFiles            copy technical-file documents, logos and signatures into the v3 storage
 * @param fetchExternalImages  also download logos/signatures that legacy linked from public image hosts
 * @param dryRun               (script only) report only: the database step is rolled back and no file is copied
 * @param reportDir            where the migration report is written
 */
@ConfigurationProperties(prefix = "app.migration")
public record MigrationProperties(String sourceUrl, String sourceUsername, String sourcePassword,
                                  LegacyS3 legacyS3, boolean copyFiles, boolean fetchExternalImages,
                                  boolean dryRun, String reportDir) {

    public record LegacyS3(String endpoint, String region, String bucket, String accessKey, String secretKey) {
    }
}
