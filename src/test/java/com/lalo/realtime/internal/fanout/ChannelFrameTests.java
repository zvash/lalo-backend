package com.lalo.realtime.internal.fanout;

import static org.assertj.core.api.Assertions.*;

import com.lalo.realtime.internal.envelope.*;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ChannelFrameTests {
    @Test
    void preservesBytesAndRejectsBadHeaders() {
        var json = new JsonMapper();
        var e = new Envelope<>("message.created", UUID.randomUUID(), UUID.randomUUID(), Instant.now(), "secret\n🚀");
        var wire = ChannelFrame.encode(json, EventType.POSTED, e);
        var frame = ChannelFrame.decode(json, wire.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(frame.payload().asBytes()).isEqualTo(json.writeValueAsBytes(e));
        assertThat(frame.toString()).doesNotContain("secret");
        for (String bad : new String[] {
            "",
            "x\n{}",
            wire.split("\n")[0],
            wire.replace("event", "unknown"),
            wire.replace("message.created", "unknown"),
            wire.replace("\"v\":1", "\"v\":2")
        })
            assertThatThrownBy(() -> ChannelFrame.decode(json, bad.getBytes(java.nio.charset.StandardCharsets.UTF_8)))
                    .isInstanceOf(RuntimeException.class);
    }
}
