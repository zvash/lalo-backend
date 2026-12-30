package comms.identity.internal.keycloak;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.time.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
class KeycloakEventsClient {
    private static final Duration REQUEST = Duration.ofSeconds(2);
    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build();
    private final JsonMapper json;
    private final Clock clock;
    private final String server;
    private final String form;
    private String token;
    private Instant refresh = Instant.MIN;

    KeycloakEventsClient(
            JsonMapper json,
            Clock clock,
            Environment environment,
            @Value("${comms.identity.events-client.server-url}") String server,
            @Value("${comms.identity.events-client.client-id}") String client,
            @Value("${comms.identity.events-client.client-secret}") String secret) {
        this.json = json;
        this.clock = clock;
        if (!valid(server, environment) || secret.isBlank() || !"comms-backend-events".equals(client))
            throw new IllegalArgumentException("Invalid comms.identity.events-client configuration");
        this.server = server.replaceFirst("/+$", "");
        this.form = "grant_type=client_credentials&client_id=" + URLEncoder.encode(client, UTF_8) + "&client_secret="
                + URLEncoder.encode(secret, UTF_8);
    }

    private static boolean valid(String server, Environment environment) {
        if ("http://keycloak:8080".equals(server) && environment.matchesProfiles("local & demo")) {
            return true;
        }
        try {
            var uri = URI.create(server);
            return uri.getHost() != null
                    && uri.getUserInfo() == null
                    && uri.getQuery() == null
                    && uri.getFragment() == null
                    && ("https".equals(uri.getScheme())
                            || "http".equals(uri.getScheme())
                                    && java.util.Set.of("127.0.0.1", "localhost", "[::1]")
                                            .contains(uri.getHost()));
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    JsonNode read(EventStream stream, long from, long to, int max) {
        var url = server + "/admin/realms/comms/" + stream.path + "?dateFrom=" + from + "&dateTo=" + to
                + "&direction=asc&first=0&max=" + max;
        var rows = send(HttpRequest.newBuilder(URI.create(url)).header("Authorization", "Bearer " + accessToken()));
        if (!rows.isArray()) throw new IllegalStateException("Invalid event response");
        return rows;
    }

    private synchronized String accessToken() {
        var now = clock.instant();
        if (!now.isBefore(refresh)) {
            var response =
                    send(HttpRequest.newBuilder(URI.create(server + "/realms/comms/protocol/openid-connect/token"))
                            .header("Content-Type", "application/x-www-form-urlencoded")
                            .POST(HttpRequest.BodyPublishers.ofString(form)));
            var value = response.path("access_token").asString("");
            if (value.isBlank()) throw new IllegalStateException("No events token");
            token = value;
            refresh = now.plusSeconds(Math.max(0, response.path("expires_in").asLong(0) - 30));
        }
        return token;
    }

    private JsonNode send(HttpRequest.Builder request) {
        try {
            var response = http.send(request.timeout(REQUEST).build(), HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() == 401) {
                synchronized (this) {
                    refresh = Instant.MIN;
                }
            }
            if (response.statusCode() != 200) throw new IllegalStateException("Keycloak request failed");
            return json.readTree(response.body());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Event request interrupted");
        } catch (IOException | tools.jackson.core.JacksonException ex) {
            throw new IllegalStateException("Cannot read Keycloak events");
        }
    }
}
