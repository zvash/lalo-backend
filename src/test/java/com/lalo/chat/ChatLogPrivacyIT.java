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
    @org.springframework.context.annotation.Import(Failure.class)
    class Production extends GroupFixture {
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
    @org.springframework.context.annotation.Import(Failure.class)
    class Local extends GroupFixture {
        @Test
        void debug(CapturedOutput output) {
            check(this, output);
        }
    }

    void check(GroupFixture f, CapturedOutput output) {
        String groupName = "GroupCanary" + UUID.randomUUID();
        var ids = List.of(f.b.user.value());
        var key = UUID.randomUUID();
        var id = UUID.fromString(
                f.created(f.create(f.a, groupName, ids, key)).get("id").asString());
        f.created(f.create(f.a, groupName, ids, key));
        f.body(f.rename(f.a, id, groupName + "new"), 200);
        f.body(f.rename(f.a, id, groupName.repeat(3)), 400);
        f.body(f.create(f.a, groupName, List.of(UUID.randomUUID()), UUID.randomUUID()), 422);
        f.body(
                f.create(
                        f.a,
                        groupName,
                        java.util.stream.Stream.generate(UUID::randomUUID)
                                .limit(101)
                                .toList(),
                        UUID.randomUUID()),
                409);
        f.body(f.rename(f.a, id, groupName + "fail"), 500);
        assertThat(f.detail(f.a, id).get("name").asString()).isEqualTo(groupName + "new");
        String text = "MessageCanary" + UUID.randomUUID();
        var data = Map.of("clientMessageId", f.key, "text", text);
        var mid = UUID.fromString(
                f.body(f.a.send(f.org, f.dm, data), 201).get("id").asString());
        f.body(f.edit(mid, text + "updated"), 200);
        f.body(f.b.edit(f.org, f.dm, mid, Map.of("text", text)), 403);
        f.body(f.edit(mid, text.repeat(300)), 400);
        f.body(f.delete(mid), 200);
        f.body(f.delete(mid), 200);
        f.body(f.b.deleteMessage(f.org, f.dm, mid), 403);
        f.body(f.edit(mid, text), 409);
        f.body(f.a.send(f.org, f.dm, data), 200);
        f.body(f.a.send(f.org, f.dm, Map.of("text", text)), 400);
        assertThat(output.getAll()).contains("/conversations/{id}/messages").doesNotContain(text, groupName);
    }

    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods = false)
    static class Failure {
        @org.springframework.context.event.EventListener
        public void fail(com.lalo.chat.events.GroupUpdated event) {
            if (event.name().endsWith("fail")) throw new IllegalStateException(event.name());
        }
    }
}
