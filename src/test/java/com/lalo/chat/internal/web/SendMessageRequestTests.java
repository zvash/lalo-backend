package com.lalo.chat.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.lalo.chat.internal.message.MessageView;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SendMessageRequestTests {
    @Test
    void normalizeWithoutTrimming() {
        var request = new SendMessageRequest(UUID.randomUUID(), "  x\r\n\te\u0000\u0301\r  ");
        assertThat(request.text()).isEqualTo("  x\n\té\n  ");
    }

    @Test
    void redactMessageText() {
        var key = UUID.randomUUID();
        var request = new SendMessageRequest(key, "Hidden text");
        var row = new MessageView(
                UUID.randomUUID(),
                1,
                MessageView.MessageKind.USER,
                UUID.randomUUID(),
                key,
                request.text(),
                1,
                Instant.now(),
                null,
                null,
                null);
        for (var value : java.util.List.of(request, row, MessageResponse.of(row)))
            assertThat(value.toString()).doesNotContain(request.text());
    }
}
