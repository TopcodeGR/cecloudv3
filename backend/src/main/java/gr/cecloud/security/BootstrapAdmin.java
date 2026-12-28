package gr.cecloud.security;

import gr.cecloud.config.AppProperties;
import gr.cecloud.user.AppUser;
import gr.cecloud.user.AppUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the first administrator from BOOTSTRAP_ADMIN_USERNAME / BOOTSTRAP_ADMIN_PASSWORD, only when no
 * administrator exists. There are no default credentials in production.
 */
@Component
public class BootstrapAdmin implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BootstrapAdmin.class);

    private final AppProperties props;
    private final AppUserRepository users;
    private final PasswordEncoder encoder;

    public BootstrapAdmin(AppProperties props, AppUserRepository users, PasswordEncoder encoder) {
        this.props = props;
        this.users = users;
        this.encoder = encoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        var admin = props.bootstrapAdmin();
        if (admin == null || admin.username() == null || admin.username().isBlank()
                || admin.password() == null || admin.password().isBlank()) {
            return;
        }
        if (users.existsByRole(AppUser.ADMIN)) {
            return;
        }
        PasswordPolicy.check(admin.username(), admin.password());
        users.save(new AppUser(admin.username().trim(), encoder.encode(admin.password()), AppUser.ADMIN, null));
        log.info("bootstrap administrator '{}' created", admin.username().trim());
    }
}
