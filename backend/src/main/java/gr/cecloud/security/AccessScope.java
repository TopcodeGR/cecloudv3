package gr.cecloud.security;

/**
 * Whose data a service call may touch. Controllers under /api/admin pass {@link #admin()}; tenant controllers
 * pass {@link #current()}, which restricts every lookup to the caller's manufacturer (other tenants' rows
 * answer 404, so their existence is not revealed).
 */
public record AccessScope(Long manufacturerId, String role) {

    public static AccessScope admin() {
        return new AccessScope(null, "ADMIN");
    }

    public static AccessScope current() {
        return new AccessScope(CurrentUser.manufacturerId(), "MANUFACTURER");
    }

    public boolean isAdmin() {
        return manufacturerId == null;
    }

    /** True when this scope may see rows of {@code ownerId}. */
    public boolean allows(Long ownerId) {
        return isAdmin() || manufacturerId.equals(ownerId);
    }
}
