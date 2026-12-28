package gr.cecloud;

import gr.cecloud.support.IntegrationTest;
import gr.cecloud.support.Session;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SecurityTest extends IntegrationTest {

    @Test
    void anonymousCallsAreRefusedAndOnlyHealthIsExposed() {
        Session anon = session();
        assertThat(anon.get("/api/products").status()).isEqualTo(401);
        assertThat(anon.get("/api/admin/clients").status()).isEqualTo(401);
        assertThat(anon.get("/api/auth/me").status()).isEqualTo(204);
        assertThat(anon.get("/actuator/health").status()).isEqualTo(200);
        assertThat(anon.get("/actuator/env").status()).isIn(401, 403);
        assertThat(anon.get("/actuator/beans").status()).isIn(401, 403);
    }

    @Test
    void writesWithoutCsrfTokenAreRefused() {
        Session s = session().withoutCsrf();
        s.get("/api/auth/me");
        assertThat(s.login(ADMIN, ADMIN_PASSWORD).status()).isEqualTo(403);
    }

    @Test
    void securityHeaders() {
        var r = session().get("/api/auth/me");
        assertThat(r.header("Content-Security-Policy")).contains("default-src 'self'").contains("frame-ancestors 'none'");
        assertThat(r.header("X-Frame-Options")).isEqualTo("DENY");
        assertThat(r.header("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(r.header("Referrer-Policy")).isEqualTo("same-origin");
    }

    @Test
    void loginRotatesTheSessionAndUsernameIsCaseInsensitive() {
        Session s = session();
        s.get("/api/auth/me");
        var r = expect(200, s.login(ADMIN.toUpperCase(), ADMIN_PASSWORD));
        assertThat(r.header("Set-Cookie")).isNotNull();
        assertThat(r.json().get("role").asString()).isEqualTo("ADMIN");
        // the rotated CSRF token is usable right away
        assertThat(s.get("/api/admin/clients").status()).isEqualTo(200);
        assertThat(s.post("/api/auth/logout", null).status()).isEqualTo(204);
        assertThat(s.get("/api/admin/clients").status()).isEqualTo(401);
    }

    @Test
    void wrongPasswordAndUnknownUserGiveTheSameAnswer() {
        var bad = session().login(ADMIN, "wrong-password-123");
        var unknown = session().login(unique("nobody"), "wrong-password-123");
        assertThat(bad.status()).isEqualTo(401);
        assertThat(unknown.status()).isEqualTo(401);
        assertThat(bad.json().get("detail").asString()).isEqualTo(unknown.json().get("detail").asString());
    }

    @Test
    void lockoutAfterFiveFailures() {
        Client c = newClient(admin());
        for (int i = 0; i < 5; i++) {
            assertThat(session().login(c.username(), "wrong-password-" + i).status()).isEqualTo(401);
        }
        assertThat(session().login(c.username(), c.password()).status()).as("locked").isEqualTo(401);
        // the administrator's password reset unlocks
        expect(204, admin().put("/api/admin/users/" + c.userId() + "/password",
                Map.of("password", "New-Client-Passw0rd")));
        assertThat(session().login(c.username(), "New-Client-Passw0rd").status()).isEqualTo(200);
    }

    @Test
    void passwordPolicy() {
        Session admin = admin();
        var shortPwd = admin.post("/api/admin/users", Map.of("username", unique("u"), "password", "short"));
        assertThat(shortPwd.status()).isEqualTo(422);
        assertThat(shortPwd.json().get("code").asString()).isEqualTo("user.passwordTooShort");
        String name = unique("someone");
        var containsName = admin.post("/api/admin/users", Map.of("username", name, "password", "x" + name + "123456"));
        assertThat(containsName.json().get("code").asString()).isEqualTo("user.passwordContainsUsername");
    }

    @Test
    void rolesAreSeparated() {
        Session admin = admin();
        Client c = newClient(admin);
        Session client = session().loggedIn(c.username(), c.password());
        assertThat(client.get("/api/admin/clients").status()).isEqualTo(403);
        assertThat(client.get("/api/products").status()).isEqualTo(200);
        // the administrator works through /api/admin, the tenant API needs a business profile
        assertThat(admin.get("/api/products").status()).isEqualTo(403);
    }

    @Test
    void deletedUserLosesTheOpenSession() {
        Session admin = admin();
        Client c = newClient(admin);
        Session client = session().loggedIn(c.username(), c.password());
        assertThat(client.get("/api/products").status()).isEqualTo(200);
        expect(204, admin.delete("/api/admin/users/" + c.userId()));
        assertThat(client.get("/api/products").status()).isEqualTo(401);
    }

    @Test
    void termsGate() {
        Session admin = admin();
        Client c = newClient(admin);
        jdbc.sql("update manufacturer set terms_accepted = false where id = ?").param(c.manufacturerId()).update();
        Session client = session().loggedIn(c.username(), c.password());
        var gated = client.get("/api/products");
        assertThat(gated.status()).isEqualTo(412);
        assertThat(gated.json().get("code").asString()).isEqualTo("TERMS_NOT_ACCEPTED");
        var terms = expect(200, client.get("/api/terms"));
        assertThat(terms.json().get("html").asString()).isEqualTo(TERMS_HTML);
        assertThat(terms.json().get("accepted").asBoolean()).isFalse();
        expect(204, client.post("/api/terms/accept", null));
        assertThat(client.get("/api/products").status()).isEqualTo(200);
    }
}
