package gr.cecloud.migration;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Map;

/**
 * Repeatable import of the oldest CE Cloud: from the admin app, or with profile {@code migration-old}
 * (scripts/migrate-old.sh).
 *
 * @param sourceUrl     the old database (only read): a JDBC URL, or postgresql://user:password@host:port/database
 * @param legacyS3      the bucket that holds the old files under {@code legacy/drive/}: only ever read
 * @param dryRun        (script only) do everything except saving: the database step is rolled back and no file is copied
 * @param copyFiles     copy technical-file documents, and logos/signatures of new manufacturers
 * @param maxFiles      stop after this many documents (0 = no limit); the next run continues
 * @param accountLinks  manual matches "oldUserId=v3ManufacturerId,...", for accounts the importer will not guess
 */
@ConfigurationProperties(prefix = "app.old-migration")
public record OldMigrationProperties(String sourceUrl, String sourceUsername, String sourcePassword,
                                     MigrationProperties.LegacyS3 legacyS3, boolean dryRun, boolean copyFiles, int maxFiles, String accountLinks, String reportDir) {

    Map<String, Long> links() {
        Map<String, Long> links = new java.util.HashMap<>();
        if (accountLinks != null && !accountLinks.isBlank()) {
            for (String pair : accountLinks.split(",")) {
                String[] p = pair.trim().split("=");
                links.put(p[0].trim(), Long.valueOf(p[1].trim()));
            }
        }
        return links;
    }
}
