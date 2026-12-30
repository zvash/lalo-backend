package fixture.keycloak;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import comms.TestImages;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public final class DevKeycloak {
    public static final GenericContainer<?> CONTAINER = freshContainer().withReuse(true);

    public static GenericContainer<?> freshContainer() {
        return new GenericContainer<>(TestImages.KEYCLOAK)
                .withCommand("start-dev", "--import-realm")
                .withEnv("PRODUCT_NAME", "Zebra")
                .withEnv("KC_BOOTSTRAP_ADMIN_USERNAME", "admin")
                .withEnv("KC_BOOTSTRAP_ADMIN_PASSWORD", "admin")
                .withCopyFileToContainer(
                        MountableFile.forHostPath("dev/keycloak/import/"), "/opt/keycloak/data/import/")
                .withCopyFileToContainer(
                        MountableFile.forHostPath("dev/keycloak/password-blacklists/"),
                        "/opt/keycloak/data/password-blacklists/")
                .withExposedPorts(8080)
                .waitingFor(Wait.forHttp("/realms/comms/.well-known/openid-configuration")
                        .forStatusCode(200)
                        .withStartupTimeout(Duration.ofMinutes(3)));
    }

    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String CLI = "comms-dev-cli";

    private DevKeycloak() {}

    public static String baseUrl() {
        return "http://" + CONTAINER.getHost() + ":" + CONTAINER.getMappedPort(8080);
    }

    public static void registerUserRealm(DynamicPropertyRegistry registry) {
        CONTAINER.start();
        String issuer = baseUrl() + "/realms/comms";
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> issuer);
        registry.add(
                "spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> issuer + "/protocol/openid-connect/certs");
    }

    private static HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return HTTP.send(request.timeout(Duration.ofSeconds(10)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static JsonNode form(String realm, String endpoint, Map<String, String> values, int status)
            throws Exception {
        String body = values.entrySet().stream()
                .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), UTF_8))
                .collect(Collectors.joining("&"));
        var response = send(HttpRequest.newBuilder(
                        URI.create(baseUrl() + "/realms/" + realm + "/protocol/openid-connect/" + endpoint))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)));
        assertThat(response.statusCode()).as(endpoint).isEqualTo(status);
        return JSON.readTree(response.body());
    }

    public static JsonNode passwordGrant(String email, String password, int status) throws Exception {
        return passwordGrant("comms", email, password, "openid", status);
    }

    public static JsonNode passwordGrant(String realm, String email, String password, String scope, int status)
            throws Exception {
        return form(
                realm,
                "token",
                Map.of(
                        "client_id",
                        CLI,
                        "grant_type",
                        "password",
                        "username",
                        email,
                        "password",
                        password,
                        "scope",
                        scope),
                status);
    }

    public static JsonNode refresh(String token, int status) throws Exception {
        return form(
                "comms",
                "token",
                Map.of("client_id", CLI, "grant_type", "refresh_token", "refresh_token", token),
                status);
    }

    public static void logout(String token) throws Exception {
        form("comms", "logout", Map.of("client_id", CLI, "refresh_token", token), 204);
    }

    private static HttpRequest.Builder admin(String path) throws Exception {
        var token = form(
                "master",
                "token",
                Map.of("client_id", "admin-cli", "grant_type", "password", "username", "admin", "password", "admin"),
                200);
        return HttpRequest.newBuilder(URI.create(baseUrl() + "/admin/realms/" + path))
                .header("Authorization", "Bearer " + token.get("access_token").asString())
                .header("Content-Type", "application/json");
    }

    public static JsonNode get(String path) throws Exception {
        var response = send(admin(path).GET());
        assertThat(response.statusCode()).isEqualTo(200);
        return JSON.readTree(response.body());
    }

    public static String createUser(String email, int status) throws Exception {
        var user = Map.of(
                "email",
                email,
                "username",
                email,
                "enabled",
                true,
                "emailVerified",
                true,
                "firstName",
                "Test",
                "lastName",
                "User");
        var response =
                send(admin("comms/users").POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(user))));
        assertThat(response.statusCode()).isEqualTo(status);
        String location = response.headers().firstValue("Location").orElse("");
        return location.substring(location.lastIndexOf('/') + 1);
    }

    public static String eventsSecret() {
        try {
            for (var client : JSON.readTree(Files.readString(Path.of("dev/keycloak/import/comms-realm.json")))
                    .get("clients")) {
                if (client.get("clientId").asString().equals("comms-backend-events"))
                    return client.get("secret").asString();
            }
            throw new IllegalStateException("Missing event client");
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String eventsToken() throws Exception {
        return form(
                        "comms",
                        "token",
                        Map.of(
                                "client_id",
                                "comms-backend-events",
                                "client_secret",
                                eventsSecret(),
                                "grant_type",
                                "client_credentials"),
                        200)
                .get("access_token")
                .asString();
    }

    public static int eventAccess(String token, String path, String method) throws Exception {
        return send(HttpRequest.newBuilder(URI.create(baseUrl() + "/admin/realms/comms/" + path))
                        .header("Authorization", "Bearer " + token)
                        .header("Content-Type", "application/json")
                        .method(method, HttpRequest.BodyPublishers.ofString("{}")))
                .statusCode();
    }
    // Exercise the actual UPDATE_PASSWORD action with a fresh test user. Keep cookies on this container only.
    public static void changeOwnPassword(String email, String current, String updated) throws Exception {
        var cookies = new LinkedHashMap<String, String>();
        var page = send(HttpRequest.newBuilder(URI.create(baseUrl()
                + "/realms/comms/protocol/openid-connect/auth?client_id=comms-web&redirect_uri=http%3A%2F%2F127.0.0.1%3A3000%2Fcallback&response_type=code&scope=openid&kc_action=UPDATE_PASSWORD&code_challenge_method=S256&code_challenge="
                + "a".repeat(43))));
        remember(page, cookies);
        page = submit(
                page,
                cookies,
                "username=" + URLEncoder.encode(email, UTF_8) + "&password=" + URLEncoder.encode(current, UTF_8));
        var next = page.headers().firstValue("location").orElseThrow();
        assertThat(next.startsWith(baseUrl() + "/realms/comms/login-actions/required-action"))
                .isTrue();
        page = send(HttpRequest.newBuilder(URI.create(next)).header("Cookie", String.join("; ", cookies.values())));
        remember(page, cookies);
        var value = URLEncoder.encode(updated, UTF_8);
        page = submit(page, cookies, "password-new=" + value + "&password-confirm=" + value);
        assertThat(page.statusCode()).isEqualTo(302);
    }

    private static HttpResponse<String> submit(HttpResponse<String> page, Map<String, String> cookies, String body)
            throws Exception {
        var action = Pattern.compile("<form[^>]*action=\"([^\"]+)").matcher(page.body());
        assertThat(action.find()).isTrue();
        var url = action.group(1).replace("&amp;", "&");
        assertThat(url.startsWith(baseUrl() + "/realms/comms/login-actions/")).isTrue();
        var response = send(HttpRequest.newBuilder(URI.create(url))
                .header("Cookie", String.join("; ", cookies.values()))
                .header("Origin", baseUrl())
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)));
        remember(response, cookies);
        return response;
    }

    private static void remember(HttpResponse<String> response, Map<String, String> cookies) {
        for (var header : response.headers().allValues("Set-Cookie")) {
            var pair = header.split(";", 2)[0];
            cookies.put(pair.split("=", 2)[0], pair);
        }
    }

    public static String resetPassword(String id, String password, int status) throws Exception {
        var credential = Map.of("type", "password", "value", password, "temporary", false);
        var response = send(admin("comms/users/" + id + "/reset-password")
                .PUT(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(credential))));
        assertThat(response.statusCode()).isEqualTo(status);
        return response.body();
    }
}
