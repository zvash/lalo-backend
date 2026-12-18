package com.lalo.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.lalo.*;
import com.lalo.chat.events.*;
import com.lalo.organizations.events.*;
import com.lalo.realtime.internal.fanout.*;
import com.lalo.shared.*;
import fixture.realtime.Protocol;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.*;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.ObjectMapper;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import({IsolatedPostgresTestConfiguration.class, ValkeyTestConfiguration.class})
@TestPropertySource(properties = "lalo.events.resubmission.cron=-")
class RealtimeEventsModuleIT {
    @MockitoBean
    JwtDecoder decoder;

    @Test
    void channelRecipients(
            Scenario scenario,
            @Autowired ChannelSubscriber channels,
            @Autowired ObjectMapper json,
            @Autowired org.springframework.modulith.events.core.EventPublicationRepository publications)
            throws Exception {
        var a = new UserId(UUID.randomUUID());
        var b = new UserId(UUID.randomUUID());
        var org = new OrgId(UUID.randomUUID());
        var dm = new ConversationId(UUID.randomUUID());
        var id = UUID.randomUUID();
        var people = List.of(a, b);
        var now = Instant.now();
        var first = new LinkedBlockingQueue<ChannelFrame>();
        var second = new LinkedBlockingQueue<ChannelFrame>();
        var controls = new LinkedBlockingQueue<MembershipFrame>();
        var removeA = channels.subscribe(a, first::add, controls::add);
        var removeB = channels.subscribe(b, second::add, controls::add);
        try {
            var events = List.of(
                    new ConversationCreated(dm, org, ConversationKind.DIRECT, null, a, people, null, now),
                    new MessagePosted(id, dm, org, 1, 1, a, people, "test", now),
                    new MessageEdited(id, dm, org, 1, 2, people, "edit", now),
                    new MessageDeleted(id, dm, org, 1, 3, people, now),
                    new ConversationRead(dm, org, b, 1),
                    new ConversationCreated(
                            new ConversationId(UUID.randomUUID()),
                            org,
                            ConversationKind.GROUP,
                            "secret",
                            a,
                            people,
                            new SystemMessage(id, 1, SystemEventType.GROUP_CREATED, a, List.of(b), null, now),
                            now));
            var types = List.of(
                    "conversation.created",
                    "message.created",
                    "message.updated",
                    "message.deleted",
                    "conversation.read");
            for (int i = 0; i < events.size(); i++) {
                scenario.publish(events.get(i))
                        .andWaitForStateChange(
                                () -> publications.findIncompletePublications().isEmpty())
                        .andVerify(done -> assertThat(done).isTrue());
                if (i == 5) break;
                for (var queue : i == 4 ? List.of(second) : List.of(first, second)) {
                    var frame = queue.poll(3, TimeUnit.SECONDS);
                    assertThat(frame).isNotNull();
                    assertThat(frame.orgId()).isEqualTo(org);
                    assertThat(frame.type().wire()).isEqualTo(types.get(i));
                    Protocol.validate(json.readTree(frame.payload().asBytes()));
                }
            }
            for (Object change : List.of(
                    new MemberJoined(org, a, MemberRole.MEMBER), new MemberRemoved(org, a, RemovalReason.LEFT))) {
                scenario.publish(change)
                        .andWaitForStateChange(() -> !controls.isEmpty())
                        .andVerify(done -> assertThat(done).isTrue());
                var control = controls.remove();
                assertThat(control.orgId()).isEqualTo(org.value());
                assertThat(control.reason()).isEqualTo(change instanceof MemberJoined ? null : "left");
            }
            assertThat(first.poll(1, TimeUnit.SECONDS)).isNull();
            assertThat(second).isEmpty();
        } finally {
            removeA.run();
            removeB.run();
        }
    }
}
