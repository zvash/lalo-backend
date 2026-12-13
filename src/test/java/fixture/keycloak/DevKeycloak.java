package fixture.keycloak;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import com.lalo.TestImages;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.stream.Collectors;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public final class DevKeycloak {
    public static final GenericContainer<?> CONTAINER = new GenericContainer<>(TestImages.KEYCLOAK)
            .withCommand("start-dev", "--import-realm")
            .withEnv("KC_BOOTSTRAP_ADMIN_USERNAME", "admin")
            .withEnv("KC_BOOTSTRAP_ADMIN_PASSWORD", "admin")
            .withCopyFileToContainer(MountableFile.forHostPath("dev/keycloak/import/"), "/opt/keycloak/data/import/")
            .withCopyFileToContainer(
                    MountableFile.forHostPath("dev/keycloak/password-blacklists/"),
                    "/opt/keycloak/data/password-blacklists/")
            .withExposedPorts(8080)
            .waitingFor(Wait.forHttp("/realms/lalo/.well-known/openid-configuration")
                    .forStatusCode(200)
                    .withStartupTimeout(Duration.ofMinutes(3)))
            .withReuse(true);
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String CLI = "lalo-dev-cli";

    private DevKeycloak() {}

    public static String baseUrl() {
        return "http://" + CONTAINER.getHost() + ":" + CONTAINER.getMappedPort(8080);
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
        return passwordGrant("lalo", email, password, "openid", status);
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
                "lalo",
                "token",
                Map.of("client_id", CLI, "grant_type", "refresh_token", "refresh_token", token),
                status);
    }

    public static void logout(String token) throws Exception {
        form("lalo", "logout", Map.of("client_id", CLI, "refresh_token", token), 204);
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
                send(admin("lalo/users").POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(user))));
        assertThat(response.statusCode()).isEqualTo(status);
        String location = response.headers().firstValue("Location").orElse("");
        return location.substring(location.lastIndexOf('/') + 1);
    }

    public static String resetPassword(String id, String password, int status) throws Exception {
        var credential = Map.of("type", "password", "value", password, "temporary", false);
        var response = send(admin("lalo/users/" + id + "/reset-password")
                .PUT(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(credential))));
        assertThat(response.statusCode()).isEqualTo(status);
        return response.body();
    }
}
