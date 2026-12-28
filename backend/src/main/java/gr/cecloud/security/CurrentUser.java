package gr.cecloud.security;

import gr.cecloud.common.Errors;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Access to the logged-in user. Tenant queries take {@link #manufacturerId()}. */
public final class CurrentUser {

    private CurrentUser() {
    }

    public static AppPrincipal principal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AppPrincipal p) {
            return p;
        }
        throw new org.springframework.security.access.AccessDeniedException("no user");
    }

    /**
     * The caller's manufacturer. A manufacturer login without a business profile (possible for legacy users)
     * owns nothing, so every tenant lookup answers 404.
     */
    public static long manufacturerId() {
        AppPrincipal p = principal();
        if (p.manufacturerId() == null) {
            throw Errors.notFound();
        }
        return p.manufacturerId();
    }
}
