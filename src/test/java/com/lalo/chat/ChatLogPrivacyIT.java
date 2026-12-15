package com.lalo.chat;

import static org.assertj.core.api.Assertions.assertThat;

import fixture.FreshLogging;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.*;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.*;

@ExtendWith(OutputCaptureExtension.class)
class ChatLogPrivacyIT {
    @Nested
    @ExtendWith(FreshLogging.class)
    @DirtiesContext
    @TestPropertySource(properties = "logging.level.root=INFO")
    class Production extends SendFixture {
        @Test
        void info(CapturedOutput output) {
            check(this, output);
        }
    }

    @Nested
    @ExtendWith(FreshLogging.class)
    @DirtiesContext
    @ActiveProfiles("local")
    @TestPropertySource(properties = {"spring.docker.compose.enabled=false", "management.server.port=0"})
    class Local extends SendFixture {
        @Test
        void debug(CapturedOutput output) {
            check(this, output);
        }
    }

    void check(SendFixture f, CapturedOutput output) {
        String text = "MessageCanary" + UUID.randomUUID();
        var data = Map.of("clientMessageId", f.key, "text", text);
        var mid = UUID.fromString(
                f.body(f.a.send(f.org, f.dm, data), 201).get("id").asString());
        f.body(f.edit(mid, text + "updated"), 200);
        f.body(f.b.edit(f.org, f.dm, mid, Map.of("text", text)), 403);
        f.body(f.edit(mid, text.repeat(300)), 400);
        f.owner
                .sql("update chat.message set body=null,deleted_at=now() where id=?")
                .param(mid)
                .update();
        f.body(f.edit(mid, text), 409);
        f.body(f.a.send(f.org, f.dm, data), 200);
        f.body(f.a.send(f.org, f.dm, Map.of("text", text)), 400);
        assertThat(output.getAll()).contains("/conversations/{id}/messages").doesNotContain(text);
    }
}
