package gr.cecloud.user;

import gr.cecloud.common.Errors;
import gr.cecloud.manufacturer.ManufacturerRepository;
import gr.cecloud.manufacturer.ManufacturerService;
import gr.cecloud.security.PasswordPolicy;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Client logins, managed by the administrator. There is no self-registration (as in the legacy app). */
@Service
@Transactional
public class UserService {

    private final AppUserRepository users;
    private final ManufacturerRepository manufacturers;
    private final ManufacturerService manufacturerService;
    private final PasswordEncoder encoder;

    public UserService(AppUserRepository users, ManufacturerRepository manufacturers,
                       ManufacturerService manufacturerService, PasswordEncoder encoder) {
        this.users = users;
        this.manufacturers = manufacturers;
        this.manufacturerService = manufacturerService;
        this.encoder = encoder;
    }

    /**
     * Creates a client login. {@code manufacturerId} attaches it to an existing business that has no login
     * (one legacy business has none); otherwise the profile is created next, as in the legacy admin app.
     */
    public AppUser create(String username, String password, Long manufacturerId) {
        String name = username.trim();
        if (users.findByUsernameIgnoreCase(name).isPresent()) {
            throw Errors.rule("user.usernameTaken");
        }
        PasswordPolicy.check(name, password);
        if (manufacturerId != null) {
            manufacturers.findById(manufacturerId).orElseThrow(Errors::notFound);
            if (users.findByManufacturerId(manufacturerId).isPresent()) {
                throw Errors.rule("user.manufacturerHasUser");
            }
        }
        return users.save(new AppUser(name, encoder.encode(password), AppUser.MANUFACTURER, manufacturerId));
    }

    /** Sets a new password and clears any lockout. */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public UserView view(long userId, java.time.Instant now) {
        AppUser u = users.findById(userId).orElseThrow(gr.cecloud.common.Errors::notFound);
        return new UserView(u.getId(), u.getUsername(), u.getRole(), u.isLocked(now), u.getManufacturerId(),
                u.getLegacyId() != null);
    }

    /** A login as the administrator sees it (never the hash). */
    public record UserView(Long id, String username, String role, boolean locked, Long manufacturerId,
                           boolean migrated) {
    }

    public void resetPassword(long userId, String password) {
        AppUser user = users.findById(userId).orElseThrow(Errors::notFound);
        PasswordPolicy.check(user.getUsername(), password);
        user.changePassword(encoder.encode(password));
    }

    /** Deletes a client login together with its business and everything under it (legacy behaviour). */
    public void delete(long userId) {
        AppUser user = users.findById(userId).orElseThrow(Errors::notFound);
        if (user.isAdmin()) {
            throw Errors.rule("user.cannotDeleteAdmin");
        }
        if (user.getManufacturerId() != null) {
            manufacturerService.delete(user.getManufacturerId());
        } else {
            users.delete(user);
        }
    }
}
