package comms.realtime;

import static fixture.organizations.OrgRequests.expect;
import static org.awaitility.Awaitility.await;

import comms.*;
import comms.identity.spi.*;
import fixture.chat.ChatRequests;
import fixture.identity.AccessProbeConfiguration;
import fixture.organizations.MembershipRows;
import fixture.web.ProbeConfiguration;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.events.EventPublication.Status;
import org.springframework.modulith.events.core.EventPublicationRepository;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.containers.GenericContainer;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "comms.events.resubmission.cron=-")
@Import({
    IsolatedPostgresTestConfiguration.class,
    IsolatedValkeyTestConfiguration.class,
    ProbeConfiguration.class,
    AccessProbeConfiguration.class
})
@DirtiesContext
abstract class OutageFixture {
    @LocalServerPort
    int port;

    @Autowired
    @Qualifier("valkey")
    GenericContainer<?> valkey;

    @Autowired
    EventPublicationRepository publications;

    ChatRequests sender;
    UUID dm;

    @BeforeEach
    void setup(@Autowired MembershipRows rows) {
        sender = new ChatRequests(port);
        var peer = new ChatRequests(port);
        for (var member : List.of(sender, peer))
            rows.put(sender.workspace, member.user, OrganizationRole.MEMBER, MembershipStatus.ACTIVE);
        dm = UUID.fromString(expect(sender.direct(sender.workspace, peer.user), 201)
                .get("id")
                .asString());
        await().until(() -> publications.findIncompletePublications().isEmpty());
    }

    String send(String text) {
        return expect(
                        sender.send(sender.workspace, dm, Map.of("clientMessageId", UUID.randomUUID(), "text", text)),
                        201)
                .get("id")
                .asString();
    }

    void failed(int expected) {
        await().until(() -> publications.countByStatus(Status.FAILED) == expected);
    }
}
