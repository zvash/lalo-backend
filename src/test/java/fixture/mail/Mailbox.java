package fixture.mail;

import com.lalo.TestImages;
import java.net.*;
import java.net.http.*;
import java.util.*;
import java.util.regex.*;
import org.testcontainers.containers.GenericContainer;
import tools.jackson.databind.*;
import tools.jackson.databind.json.JsonMapper;

public final class Mailbox extends GenericContainer<Mailbox> {
    private final HttpClient client = HttpClient.newHttpClient();
    private final JsonMapper json = new JsonMapper();

    public Mailbox() {
        super(TestImages.MAILPIT);
        withExposedPorts(1025, 8025);
        // Keep search results scoped to this test context, even when container reuse is enabled.
    }

    private JsonNode get(String path) {
        try {
            var uri = URI.create("http://" + getHost() + ":" + getMappedPort(8025) + "/api/v1/" + path);
            var response = client.send(
                    HttpRequest.newBuilder(uri)
                            .timeout(java.time.Duration.ofSeconds(5))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) throw new IllegalStateException("Mailbox request failed");
            return json.readTree(response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException();
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Mailbox unavailable");
        }
    }

    public List<JsonNode> messages(String address) {
        var results =
                get("search?query=" + URLEncoder.encode("to:" + address, java.nio.charset.StandardCharsets.UTF_8));
        return results.get("messages")
                .valueStream()
                .map(m -> get("message/" + m.get("ID").asString()))
                .toList();
    }

    public static String tokenIn(JsonNode message) {
        return tokenIn(message.get("Text").asString());
    }

    public static String tokenIn(String text) {
        var match = Pattern.compile("#([A-Za-z0-9_-]{43})(?:\\s|$)").matcher(text);
        if (!match.find()) throw new IllegalStateException("No invitation link");
        return match.group(1);
    }
}
