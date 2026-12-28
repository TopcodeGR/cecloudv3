package gr.cecloud.user;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** A login. ADMIN = the consultancy; MANUFACTURER = a client, linked to exactly one manufacturer. */
@Entity
@Table(name = "app_user")
public class AppUser {

    public static final String ADMIN = "ADMIN";
    public static final String MANUFACTURER = "MANUFACTURER";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String username;
    private String passwordHash;
    private String role;
    private Long manufacturerId;
    private boolean enabled = true;
    private int failedLogins;
    private Instant lockedUntil;
    private UUID legacyId;
    private Instant createdAt = Instant.now();

    protected AppUser() {
    }

    public AppUser(String username, String passwordHash, String role, Long manufacturerId) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.role = role;
        this.manufacturerId = manufacturerId;
    }

    public boolean isLocked(Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    /** Counts a failed login; locks the account for {@code lockFor} after {@code maxFailures} failures. */
    public void loginFailed(Instant now, int maxFailures, java.time.Duration lockFor) {
        failedLogins++;
        if (failedLogins >= maxFailures) {
            lockedUntil = now.plus(lockFor);
            failedLogins = 0;
        }
    }

    public void loginSucceeded() {
        failedLogins = 0;
        lockedUntil = null;
    }

    public void changePassword(String newHash) {
        this.passwordHash = newHash;
        loginSucceeded();
    }

    public Long getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getRole() {
        return role;
    }

    public boolean isAdmin() {
        return ADMIN.equals(role);
    }

    public Long getManufacturerId() {
        return manufacturerId;
    }

    public void setManufacturerId(Long manufacturerId) {
        this.manufacturerId = manufacturerId;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public int getFailedLogins() {
        return failedLogins;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }

    public UUID getLegacyId() {
        return legacyId;
    }
}
