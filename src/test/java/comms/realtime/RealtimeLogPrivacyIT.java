package comms.realtime;

import static fixture.organizations.OrgRequests.expect;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import comms.identity.spi.*;
import fixture.FreshLogging;
import fixture.chat.ChatRequests;
import fixture.organizations.MembershipRows;
import fixture.organizations.OrgRequests;
import fixture.realtime.RealtimeClient;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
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
        void privateFrames(CapturedOutput output, @Autowired MembershipRows rows) throws Exception {
            String secret = "ChatCanary" + UUID.randomUUID();
            int start = output.getAll().length();
            var creator = new OrgRequests(port);
            rows.put(sender.workspace, creator.user, OrganizationRole.MEMBER, MembershipStatus.ACTIVE);
            var base = ChatRequests.path(sender.workspace);
            String path;
            var ticket = RealtimeClient.ticket(port, sender.token);
            try (var client = new RealtimeClient(port, ticket)) {
                client.ready();
                var body = Map.of("name", secret, "memberIds", List.of(sender.user.value()));
                var group = expect(creator.send("POST", base + "groups", body, UUID.randomUUID()), 201);
                path = base + group.get("id").asString();
                client.next("conversation.created");
                client.next("message.created");
                expect(creator.patch(path, Map.of("name", secret + "rename")), 200);
                client.next("message.created");
                client.next("conversation.updated");
                var id = send(secret);
                client.next("message.created");
                expect(sender.edit(sender.workspace, dm, id, Map.of("text", secret + "edit")), 200);
                client.next("message.updated");
                expect(sender.deleteMessage(sender.workspace, dm, id), 200);
                client.next("message.deleted");
            }
            valkey.stop();
            expect(creator.patch(path, Map.of("name", secret + "failed")), 200);
            var id = send(secret);
            expect(sender.edit(sender.workspace, dm, id, Map.of("text", secret + "edit")), 200);
            expect(sender.deleteMessage(sender.workspace, dm, id), 200);
            failed(4);
            await().until(() -> output.getAll()
                            .substring(start)
                            .lines()
                            .filter(line -> line.contains("SimpleAsyncUncaughtExceptionHandler"))
                            .count()
                    >= 4);
            var logs = output.getAll().substring(start);
            assertThat(logs.contains(secret) || logs.contains(ticket) || logs.contains("?ticket="))
                    .isFalse();
            assertThat(logs.lines()
                            .filter(line -> line.contains("SimpleAsyncUncaughtExceptionHandler"))
                            .count())
                    .isEqualTo(4);
        }
    }
}
