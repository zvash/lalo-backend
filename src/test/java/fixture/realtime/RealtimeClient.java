package fixture.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import fixture.web.ProbeConfiguration;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public final class RealtimeClient implements WebSocket.Listener, AutoCloseable {
    private static final HttpClient CLIENT = HttpClient.newHttpClient();
    private static final JsonMapper JSON = new JsonMapper();
    private final java.util.concurrent.LinkedBlockingQueue<JsonNode> events =
            new java.util.concurrent.LinkedBlockingQueue<>();
    private final StringBuilder buffer = new StringBuilder();
    private final CompletableFuture<JsonNode> first = new CompletableFuture<>();
    public final CompletableFuture<Integer> closed = new CompletableFuture<>();
    public final WebSocket socket;
    public volatile String reason;

    public RealtimeClient(int port, String ticket, String... headers) {
        var builder = CLIENT.newWebSocketBuilder();
        for (int i = 0; i < headers.length; i += 2) builder.header(headers[i], headers[i + 1]);
        socket = builder.buildAsync(URI.create("ws://127.0.0.1:" + port + "/v1/realtime?ticket=" + ticket), this)
                .orTimeout(10, TimeUnit.SECONDS)
                .join();
    }

    public static String ticket(int port, String token) {
        var response = ProbeConfiguration.client(port)
                .post()
                .uri("/v1/realtime/tickets")
                .headers(h -> h.setBearerAuth(token))
                .retrieve()
                .toEntity(String.class);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        return JSON.readTree(response.getBody()).path("ticket").asString();
    }

    public static String createWorkspace(int port, String token) {
        var slug = "rt-" + UUID.randomUUID();
        var response = ProbeConfiguration.client(port)
                .post()
                .uri("/v1/orgs")
                .headers(h -> h.setBearerAuth(token))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("name", "Socket test", "slug", slug))
                .retrieve()
                .toEntity(String.class);
        assertThat(response.getStatusCode().value()).isEqualTo(201);
        var list = ProbeConfiguration.client(port)
                .get()
                .uri("/v1/me/workspaces")
                .headers(h -> h.setBearerAuth(token))
                .retrieve()
                .body(String.class);
        return JSON.readTree(list)
                .valueStream()
                .filter(row -> row.get("orgId")
                        .equals(JSON.readTree(response.getBody()).get("id")))
                .findFirst()
                .orElseThrow()
                .get("workspaceId")
                .asString();
    }

    @Override
    public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
        buffer.append(data);
        if (last) {
            var frame = JSON.readTree(buffer.toString());
            if (!first.complete(frame)) events.add(frame);
            buffer.setLength(0);
        }
        ws.request(1);
        return null;
    }

    @Override
    public CompletionStage<?> onClose(WebSocket ws, int status, String message) {
        reason = message;
        closed.complete(status);
        return null;
    }

    @Override
    public void onError(WebSocket ws, Throwable failure) {
        first.completeExceptionally(failure);
        closed.completeExceptionally(failure);
    }

    public JsonNode ready() {
        return ready(25000);
    }

    public JsonNode ready(int interval) {
        var event = first.orTimeout(6, TimeUnit.SECONDS).join();
        Protocol.validate(event);
        assertThat(event.path("type").asString()).isEqualTo("session.ready");
        assertThat(UUID.fromString(event.path("eventId").asString()).version()).isEqualTo(7);
        assertThat(event.path("workspaceId").isNull()).isTrue();
        assertThat(event.path("data").path("heartbeatIntervalMs").asInt()).isEqualTo(interval);
        return event.path("data").path("workspaceIds");
    }

    public JsonNode next(String type) throws InterruptedException {
        return within(type, System.nanoTime() + TimeUnit.SECONDS.toNanos(6));
    }

    public JsonNode within(String type, long deadlineNanos) throws InterruptedException {
        var remaining = deadlineNanos - System.nanoTime();
        assertThat(remaining).as(type).isPositive();
        var event = events.poll(remaining, TimeUnit.NANOSECONDS);
        assertThat(event).as(type).isNotNull();
        Protocol.validate(event);
        assertThat(event.path("type").asString()).isEqualTo(type);
        return event;
    }

    public void quiet() throws InterruptedException {
        assertThat(events.poll(2, TimeUnit.SECONDS)).isNull();
    }

    public boolean receivedFrame() {
        return first.isDone();
    }

    public int closeCode() {
        return closed.orTimeout(6, TimeUnit.SECONDS).join();
    }

    @Override
    public void close() {
        if (!closed.isDone() && !socket.isOutputClosed())
            socket.sendClose(1000, "").join();
        closeCode();
    }
}
