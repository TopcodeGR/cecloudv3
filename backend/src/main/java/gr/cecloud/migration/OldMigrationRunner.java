package gr.cecloud.migration;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Profile {@code migration-old}: runs the import once and exits (status 1 when it failed). */
@Component
@ConditionalOnProperty(prefix = "app.old-migration", name = "mongo-uri")
@Order(Ordered.LOWEST_PRECEDENCE)
class OldMigrationRunner implements ApplicationRunner {

    private final OldImporter importer;
    private final ConfigurableApplicationContext context;

    OldMigrationRunner(OldImporter importer, ConfigurableApplicationContext context) {
        this.importer = importer;
        this.context = context;
    }

    @Override
    public void run(ApplicationArguments args) {
        int code = importer.run().failed() ? 1 : 0;
        System.exit(SpringApplication.exit(context, () -> code));
    }
}
