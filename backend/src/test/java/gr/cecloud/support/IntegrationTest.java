package gr.cecloud.support;

import com.sun.net.httpserver.HttpServer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Full application on a random port against PostgreSQL 18 in a container (shared by all test classes),
 * files on a temporary folder, a local HTTP server standing in for TERMS_URL.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class IntegrationTest {

    public static final String ADMIN = "admin";
    public static final String ADMIN_PASSWORD = "Test-Root-Passw0rd-2026";
    public static final String TERMS_HTML = "<h1>Όροι χρήσης</h1><p>test terms</p>";

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");
    static final HttpServer TERMS;
    static final Path BLOBS;
    private static final AtomicInteger SEQ = new AtomicInteger();

    static {
        POSTGRES.start();
        try {
            BLOBS = Files.createTempDirectory("cecloud-test-blobs");
            TERMS = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        TERMS.createContext("/terms.html", ex -> {
            byte[] b = TERMS_HTML.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        TERMS.start();
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        // plain http in tests; production keeps Secure cookies (SECURE_COOKIES defaults to true)
        r.add("server.servlet.session.cookie.secure", () -> "false");
        r.add("app.storage.type", () -> "filesystem");
        r.add("app.storage.fs-root", BLOBS::toString);
        r.add("app.bootstrap-admin.username", () -> ADMIN);
        r.add("app.bootstrap-admin.password", () -> ADMIN_PASSWORD);
        r.add("app.public-base-url", () -> "https://cecloud.test");
        r.add("app.migration.report-dir", () -> BLOBS.resolve("migration-reports").toString());
        // the v2 source is the database that MigrationTest creates; no buckets, no oldest version
        r.add("app.migration.source-url", () -> databaseUrl("legacy_fixture"));
        r.add("app.migration.source-username", IntegrationTest::databaseUser);
        r.add("app.migration.source-password", IntegrationTest::databasePassword);
        r.add("app.migration.copy-files", () -> "false");
        r.add("app.migration.legacy-s3.access-key", () -> "test");
        r.add("app.migration.legacy-s3.secret-key", () -> "test");
        r.add("app.old-migration.source-url", () -> "");
        r.add("app.old-migration.report-dir", () -> BLOBS.resolve("migration-reports").toString());
        r.add("app.terms.url", () -> "http://127.0.0.1:" + TERMS.getAddress().getPort() + "/terms.html");
    }

    /** JDBC URL of another database in the same container. */
    protected static String databaseUrl(String database) {
        return POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/" + database);
    }

    protected static String databaseUser() {
        return POSTGRES.getUsername();
    }

    protected static String databasePassword() {
        return POSTGRES.getPassword();
    }

    @LocalServerPort
    protected int port;

    @Autowired
    protected JdbcClient jdbc;

    protected Session session() {
        return new Session("http://localhost:" + port);
    }

    protected Session admin() {
        return session().loggedIn(ADMIN, ADMIN_PASSWORD);
    }

    /** A unique name for this JVM run, so tests never collide. */
    protected static String unique(String prefix) {
        return prefix + "-" + SEQ.incrementAndGet() + "-" + UUID.randomUUID().toString().substring(0, 6);
    }

    /** A client created by the administrator: login + business profile. */
    protected record Client(long userId, long manufacturerId, String username, String password, String publicId) {
    }

    protected Client newClient(Session admin) {
        String username = unique("client");
        String password = "Client-Passw0rd-" + UUID.randomUUID().toString().substring(0, 4);
        var u = admin.post("/api/admin/users", Map.of("username", username, "password", password));
        expect(200, u);
        long userId = u.json().get("id").asLong();
        var m = admin.post("/api/admin/users/" + userId + "/manufacturer", Map.of(
                "businessName", "Μηχανουργική " + username, "vatNumber", "999999999", "taxOffice", "Α ΘΕΣ/ΝΙΚΗΣ",
                "country", "GR", "city", "Θεσσαλονίκη", "postalCode", "54627", "street", "Εγνατίας",
                "streetNumber", "1", "phone", "2310000000", "language", "el"));
        expect(200, m);
        return new Client(userId, m.json().get("id").asLong(), username, password, m.json().get("publicId").asString());
    }

    protected static Session.Response expect(int status, Session.Response r) {
        if (r.status() != status) {
            throw new AssertionError("expected " + status + " but got " + r.status() + ": " + r.text());
        }
        return r;
    }
}
