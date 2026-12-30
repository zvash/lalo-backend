package smoke;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;

class SmokeSafetyTests {
    HttpServer server;
    String local;
    static final String SECRET = "synthetic-private-value";
    AtomicInteger requests = new AtomicInteger();

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        local = "http://127.0.0.1:" + server.getAddress().getPort();
        server.createContext("/", exchange -> {
            requests.incrementAndGet();
            String path = exchange.getRequestURI().getPath();
            int status = path.equals("/v1/me") ? 401 : path.endsWith("/registrations") ? 302 : 500;
            byte[] body = ("{\"code\":\"UNAUTHENTICATED\",\"detail\":\"" + SECRET + "\"}").getBytes(UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/problem+json");
            exchange.getResponseHeaders().set("Set-Cookie", "session=" + SECRET);
            exchange.getResponseHeaders().set("Location", local + "/untrusted?secret=" + SECRET);
            exchange.sendResponseHeaders(status, body.length);
            try (var out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    Map<String, String> settings() {
        return Map.of(
                "PRODUCT_NAME",
                "Zebra",
                "SMOKE_API",
                local,
                "SMOKE_ISSUER",
                local + "/realms/comms",
                "SMOKE_MAILBOX",
                "mailpit:" + local);
    }

    @Test
    void defaults() {
        var t = SmokeTarget.from(Map.of("PRODUCT_NAME", "Zebra"));
        assertThat(t.api).isEqualTo("http://localhost:8080");
        assertThat(t.login).isNull();
        assertThat(t.local()).isTrue();
    }

    @Test
    void beforeNetwork() {
        for (var change : List.of(
                Map.of("SMOKE_API", "http://192.0.2.1:8080"),
                Map.of("SMOKE_TARGET", "production"),
                Map.of("SMOKE_TARGET", "unknown"),
                Map.of("SMOKE_TARGET", "staging"),
                Map.of("SMOKE_MAILBOX", "mailpit:https://example.org"),
                Map.of("SMOKE_ISSUER", "https://example.org/realms/comms"),
                Map.of("SMOKE_DOMAIN", "example.com"),
                Map.of("SMOKE_SIGNUP", "comms-web:https://example.org/callback"),
                Map.of("SMOKE_TOKENS", "password:other"),
                Map.of("SMOKE_API", "http://" + SECRET + "@localhost:8080"))) {
            var map = new HashMap<>(settings());
            map.putAll(change);
            assertThatThrownBy(() -> {
                        try (var run = new SmokeChecks(SmokeTarget.from(map), s -> {})) {
                            run.run();
                        }
                    })
                    .isInstanceOf(AssertionError.class)
                    .hasMessageStartingWith("SMOKE_")
                    .hasMessageNotContaining(SECRET);
        }
        assertThat(requests.get()).isZero();
    }

    @Test
    void actionsAndCallbacks() {
        var target = SmokeTarget.from(settings());
        for (String bad : List.of(
                "https://example.org/realms/comms/login-actions/action-token",
                target.issuer + "/login-actions/%2e%2e/token",
                target.issuer + "/login-actions/../../admin",
                local + "/admin",
                target.issuer + "/login-actions/action-token#fragment"))
            assertThatThrownBy(() -> target.action(bad)).isInstanceOf(AssertionError.class);
        try (var pages = new KeycloakPages(target, target.signup)) {
            assertThatThrownBy(() -> pages.register(SECRET, SECRET, SECRET))
                    .isInstanceOf(AssertionError.class)
                    .hasMessage("Unsafe Keycloak action");
            for (String callback : List.of(
                    target.signup.redirect() + "?state=bad&code=" + SECRET,
                    target.signup.redirect() + ".other?state=bad&code=" + SECRET))
                assertThatThrownBy(() -> pages.code(callback))
                        .isInstanceOf(AssertionError.class)
                        .hasMessageNotContaining(SECRET);
        }
        assertThat(requests.get()).isEqualTo(1);
    }

    @Test
    void redaction() {
        var output = new ArrayList<String>();
        try (var run = new SmokeChecks(SmokeTarget.from(settings()), output::add)) {
            var error = catchThrowable(run::run);
            assertThat(error)
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("HTTP 500")
                    .hasNoCause();
            output.add(error.toString());
        }
        assertThat(output)
                .anyMatch(s -> s.startsWith("PASS F1.0"))
                .allMatch(s -> !s.contains(SECRET) && !s.contains("@") && !s.contains("http:"));
        assertThat(requests.get()).isEqualTo(2);
    }
}
