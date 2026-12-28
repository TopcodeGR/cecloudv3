package gr.cecloud.security;

import java.io.Serializable;

/** What the session remembers about the logged-in user. */
public record AppPrincipal(Long userId, String username, String role, Long manufacturerId) implements Serializable {

    public boolean isAdmin() {
        return "ADMIN".equals(role);
    }
}
