package smoke;

import static smoke.Http.*;

import java.net.URI;
import java.net.http.*;
import java.util.concurrent.*;
import tools.jackson.databind.JsonNode;

final class RealtimeSocket implements WebSocket.Listener, AutoCloseable {
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(TIMEOUT)
            .proxy(HttpClient.Builder.NO_PROXY)
            .build();
    private final LinkedBlockingQueue<JsonNode> frames = new LinkedBlockingQueue<>();
    private final StringBuilder buffer = new StringBuilder();
    private final WebSocket socket;
    private final URI endpoint;

    RealtimeSocket(SmokeTarget target, String ticket) {
        check(ticket.matches("[A-Za-z0-9_-]{43}"), "Ticket");
        endpoint = URI.create(target.api.replaceFirst("^http", "ws") + "/v1/realtime?ticket=" + ticket);
        try {
            socket = connect();
        } catch (RuntimeException failure) {
            client.shutdownNow();
            throw new AssertionError("Upgrade");
        }
    }

    private WebSocket connect() {
        return client.newWebSocketBuilder()
                .connectTimeout(TIMEOUT)
                .buildAsync(endpoint, this)
                .orTimeout(10, TimeUnit.SECONDS)
                .join();
    }

    void rejectReuse() {
        try {
            connect().abort();
            throw new AssertionError("Reused ticket");
        } catch (CompletionException failure) {
            check(
                    failure.getCause() instanceof WebSocketHandshakeException e
                            && e.getResponse().statusCode() == 401,
                    "Reuse status");
        }
    }

    @Override
    public CompletionStage<?> onText(WebSocket ws, CharSequence part, boolean last) {
        buffer.append(part);
        if (last) {
            frames.add(JSON.readTree(buffer.toString()));
            buffer.setLength(0);
        }
        ws.request(1);
        return null;
    }

    private JsonNode poll(long nanos) {
        try {
            return frames.poll(nanos, TimeUnit.NANOSECONDS);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted");
        }
    }

    JsonNode next(String type, long deadline) {
        var event = poll(deadline - System.nanoTime());
        check(event != null && event.path("type").asString("").equals(type), "Expected " + type);
        return event.get("data");
    }

    void quiet(long deadline) {
        check(
                poll(deadline - System.nanoTime()) == null && !socket.isInputClosed(),
                "Unexpected delivery or disconnect");
    }

    public void close() {
        try {
            socket.sendClose(1000, "").orTimeout(2, TimeUnit.SECONDS).join();
        } finally {
            socket.abort();
            client.shutdownNow();
        }
    }
}
