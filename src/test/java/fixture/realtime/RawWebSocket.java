package fixture.realtime;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.Socket;
import java.util.TreeMap;
import tools.jackson.databind.json.JsonMapper;

/** Inspect HTTP refusal bodies and duplicate headers unavailable through the JDK WebSocket API. */
public final class RawWebSocket {
    private RawWebSocket() {}

    public static int ignorePings(int port, String ticket) throws IOException {
        try (var socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(5000);
            var request = "GET /v1/realtime?ticket=" + ticket + " HTTP/1.1\r\nHost: 127.0.0.1:" + port
                    + "\r\nConnection: Upgrade\r\nUpgrade: websocket\r\nSec-WebSocket-Version: 13\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n\r\n";
            socket.getOutputStream().write(request.getBytes(US_ASCII));
            var input = new java.io.DataInputStream(socket.getInputStream());
            int tail = 0;
            while (tail != 0x0d0a0d0a) tail = (tail << 8) | input.readUnsignedByte();
            int pings = 0;
            while (true) {
                int opcode = input.readUnsignedByte() & 15;
                int length = input.readUnsignedByte();
                if (length == 126) length = input.readUnsignedShort();
                if (opcode == 8) {
                    assertThat(pings).isEqualTo(2);
                    return input.readUnsignedShort();
                }
                if (opcode == 9) pings++;
                input.skipNBytes(length);
            }
        }
    }

    public static int upgrade(int port, String query, String headers) throws IOException {
        try (var socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(6000);
            var request = "GET /v1/realtime" + query + " HTTP/1.1\r\nHost: 127.0.0.1:" + port
                    + "\r\nConnection: Upgrade\r\nUpgrade: websocket\r\nSec-WebSocket-Version: 13\r\n"
                    + "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n" + headers + "\r\n";
            socket.getOutputStream().write(request.getBytes(US_ASCII));
            var reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), US_ASCII));
            int status = Integer.parseInt(reader.readLine().split(" ")[1]);
            var fields = new TreeMap<String, String>(String.CASE_INSENSITIVE_ORDER);
            for (String line; !(line = reader.readLine()).isEmpty(); ) {
                int i = line.indexOf(':');
                fields.put(line.substring(0, i), line.substring(i + 1).trim());
            }
            if (status == 101) {
                assertThat(fields).doesNotContainKey("Sec-WebSocket-Extensions");
            } else {
                assertThat(fields.get("Content-Type")).startsWith("application/problem+json");
                assertThat(fields.get("Cache-Control")).isEqualTo("no-store");
                if (status == 503) assertThat(fields.get("Retry-After")).isEqualTo("1");
                var body = new char[Integer.parseInt(fields.get("Content-Length"))];
                for (int n = 0; n < body.length; ) {
                    int read = reader.read(body, n, body.length - n);
                    if (read < 0) throw new IOException("Short response");
                    n += read;
                }
                var problem = new JsonMapper().readTree(new String(body));
                assertThat(problem.has("instance")).isFalse();
                assertThat(problem.path("traceId").asString()).isNotBlank();
                assertThat(problem.path("code").asString())
                        .isEqualTo(
                                switch (status) {
                                    case 401 -> "UNAUTHENTICATED";
                                    case 403 -> "FORBIDDEN";
                                    case 503 -> "REALTIME_UNAVAILABLE";
                                    default -> throw new AssertionError(status);
                                });
            }
            return status;
        }
    }
}
