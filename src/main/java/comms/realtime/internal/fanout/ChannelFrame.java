package comms.realtime.internal.fanout;

import comms.realtime.internal.envelope.Envelope;
import comms.realtime.internal.envelope.EventType;
import comms.shared.WorkspaceId;
import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;
import org.springframework.web.socket.TextMessage;
import tools.jackson.databind.ObjectMapper;

/** Only the header is decoded on the subscriber thread. The payload is shared across devices. */
public record ChannelFrame(EventType type, WorkspaceId workspaceId, Instant sourceTime, TextMessage payload) {
    private record Header(int v, String kind, EventType type, UUID workspaceId, Instant sourceTime) {}

    static String encode(ObjectMapper json, EventType type, Envelope<?> event) {
        var header = new Header(1, "event", type, event.workspaceId(), event.occurredAt());
        return json.writeValueAsString(header) + "\n" + json.writeValueAsString(event);
    }

    static ChannelFrame decode(ObjectMapper json, byte[] bytes) {
        int end = 0;
        while (end < bytes.length && end < 1024 && bytes[end] != '\n') end++;
        if (end >= 1024 || end + 3 >= bytes.length || bytes[end + 1] != '{' || bytes[bytes.length - 1] != '}')
            throw new IllegalArgumentException("Invalid channel frame");
        var header = json.readValue(bytes, 0, end, Header.class);
        if (header.v != 1
                || !"event".equals(header.kind)
                || header.type == null
                || header.workspaceId == null
                || header.sourceTime == null) throw new IllegalArgumentException("Invalid event header");
        return new ChannelFrame(
                header.type,
                new WorkspaceId(header.workspaceId),
                header.sourceTime,
                new TextMessage(Arrays.copyOfRange(bytes, end + 1, bytes.length)));
    }

    @Override
    public String toString() {
        return "ChannelFrame[type=" + type + "]";
    }
}
