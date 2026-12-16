package com.lalo.realtime;

import static fixture.organizations.OrgRequests.expect;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import fixture.FreshLogging;
import fixture.realtime.RealtimeClient;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.*;
import org.springframework.test.context.*;

@ExtendWith(OutputCaptureExtension.class)
class RealtimeLogPrivacyIT {
    @Nested
    @TestPropertySource(properties = "logging.level.root=INFO")
    class Production extends Privacy {}

    @Nested
    @ActiveProfiles("local")
    @TestPropertySource(properties = {"spring.docker.compose.enabled=false", "management.server.port=0"})
    class Local extends Privacy {}

    @ExtendWith(FreshLogging.class)
    abstract static class Privacy extends OutageFixture {
        @Test
        void privateFrames(CapturedOutput output) throws Exception {
            String secret = "ChatCanary" + UUID.randomUUID();
            int start = output.getAll().length();
            var ticket = RealtimeClient.ticket(port, sender.token);
            try (var client = new RealtimeClient(port, ticket)) {
                client.ready();
                var id = send(secret);
                client.next("message.created");
                expect(sender.edit(sender.org, dm, id, Map.of("text", secret + "edit")), 200);
                client.next("message.updated");
                expect(sender.deleteMessage(sender.org, dm, id), 200);
                client.next("message.deleted");
            }
            valkey.stop();
            var id = send(secret);
            expect(sender.edit(sender.org, dm, id, Map.of("text", secret + "edit")), 200);
            expect(sender.deleteMessage(sender.org, dm, id), 200);
            failed(3);
            await().until(() -> output.getAll()
                            .substring(start)
                            .lines()
                            .filter(line -> line.contains("SimpleAsyncUncaughtExceptionHandler"))
                            .count()
                    >= 3);
            var logs = output.getAll().substring(start);
            assertThat(logs.contains(secret) || logs.contains(ticket) || logs.contains("?ticket="))
                    .isFalse();
            assertThat(logs.lines()
                            .filter(line -> line.contains("SimpleAsyncUncaughtExceptionHandler"))
                            .count())
                    .isEqualTo(3);
        }
    }
}
