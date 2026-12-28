package gr.cecloud.security;

import gr.cecloud.user.AppUser;
import gr.cecloud.user.AppUserRepository;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.util.Optional;

/** Verifies credentials with lockout: 5 failed attempts lock the login for 15 minutes. One generic error. */
@Service
public class LoginService {

    public static final int MAX_FAILURES = 5;
    public static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    /** Spent on unknown usernames so that response time does not reveal which usernames exist. */
    private final String dummyHash;

    private final AppUserRepository users;
    private final PasswordEncoder encoder;
    private final Clock clock;

    public LoginService(AppUserRepository users, PasswordEncoder encoder, Clock clock) {
        this.users = users;
        this.encoder = encoder;
        this.clock = clock;
        this.dummyHash = encoder.encode("timing-equaliser-not-a-password");
    }

    /** @throws BadCredentialsException for unknown user, wrong password, locked or disabled login */
    @Transactional(propagation = Propagation.REQUIRES_NEW, noRollbackFor = BadCredentialsException.class)
    public AppPrincipal authenticate(String username, String password) {
        String name = username == null ? "" : username.trim();
        Optional<AppUser> found = name.isEmpty() ? Optional.empty() : users.findByUsernameIgnoreCase(name);
        if (found.isEmpty()) {
            encoder.matches(password == null ? "" : password, dummyHash);
            throw new BadCredentialsException("bad credentials");
        }
        AppUser user = found.get();
        var now = clock.instant();
        if (!user.isEnabled() || user.isLocked(now)) {
            throw new BadCredentialsException("bad credentials");
        }
        if (password == null || !encoder.matches(password, user.getPasswordHash())) {
            user.loginFailed(now, MAX_FAILURES, LOCK_DURATION);
            throw new BadCredentialsException("bad credentials");
        }
        user.loginSucceeded();
        return new AppPrincipal(user.getId(), user.getUsername(), user.getRole(), user.getManufacturerId());
    }
}
