package comms.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import comms.*;
import comms.chat.events.*;
import comms.organizations.events.*;
import comms.realtime.internal.fanout.*;
import comms.shared.*;
import fixture.realtime.Protocol;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.events.EventPublication.Status;
import org.springframework.modulith.events.ResubmissionOptions;
import org.springframework.modulith.test.*;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.ObjectMapper;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import({IsolatedPostgresTestConfiguration.class, ValkeyTestConfiguration.class})
@TestPropertySource(properties = "comms.events.resubmission.cron=-")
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
        var org = new WorkspaceId(UUID.randomUUID());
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
                    new ConversationRead(dm, org, b, 1));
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
                for (var queue : i == 4 ? List.of(second) : List.of(first, second)) {
                    var frame = queue.poll(3, TimeUnit.SECONDS);
                    assertThat(frame).isNotNull();
                    assertThat(frame.workspaceId()).isEqualTo(org);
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
                assertThat(control.workspaceId()).isEqualTo(org.value());
                assertThat(control.reason()).isEqualTo(change instanceof MemberJoined ? null : "left");
            }
            assertThat(first.poll(1, TimeUnit.SECONDS)).isNull();
            assertThat(second).isEmpty();
        } finally {
            removeA.run();
            removeB.run();
        }
    }

    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    FanoutPublisher fanout;

    @Test
    void groupRecipients(
            Scenario scenario,
            @Autowired ChannelSubscriber channels,
            @Autowired ObjectMapper json,
            @Autowired org.springframework.modulith.events.core.EventPublicationRepository publications,
            @Autowired org.springframework.modulith.events.FailedEventPublications failed)
            throws Exception {
        var a = new UserId(UUID.randomUUID());
        var b = new UserId(UUID.randomUUID());
        var c = new UserId(UUID.randomUUID());
        var org = new WorkspaceId(UUID.randomUUID());
        var group = new ConversationId(UUID.randomUUID());
        var people = List.of(a, b);
        var all = List.of(a, b, c);
        var now = Instant.now();
        var created = new SystemMessage(UUID.randomUUID(), 1, SystemEventType.GROUP_CREATED, a, List.of(b), null, now);
        var added = new SystemMessage(UUID.randomUUID(), 2, SystemEventType.MEMBERS_ADDED, a, List.of(c), null, now);
        var rename = new SystemMessage(UUID.randomUUID(), 3, SystemEventType.GROUP_RENAMED, a, List.of(), "New", now);
        var left = new SystemMessage(UUID.randomUUID(), 4, SystemEventType.MEMBER_LEFT, a, List.of(a), null, now);
        var change =
                new SystemMessage(UUID.randomUUID(), 5, SystemEventType.CREATOR_CHANGED, null, List.of(b), null, now);
        var events = List.of(
                new ConversationCreated(group, org, ConversationKind.GROUP, "Team", a, people, created, now),
                new GroupMembersAdded(group, org, a, List.of(c), all, added, "Team", a, 3),
                new GroupUpdated(group, org, "New", a, all, rename, 3),
                new GroupMembersRemoved(
                        group,
                        org,
                        a,
                        List.of(a),
                        GroupRemovalReason.LEFT,
                        b,
                        List.of(b, c),
                        List.of(left, change),
                        "New",
                        b,
                        2));
        var first = new LinkedBlockingQueue<ChannelFrame>();
        var second = new LinkedBlockingQueue<ChannelFrame>();
        var third = new LinkedBlockingQueue<ChannelFrame>();
        var removeA = channels.subscribe(a, first::add, ignored -> {});
        var removeB = channels.subscribe(b, second::add, ignored -> {});
        var removeC = channels.subscribe(c, third::add, ignored -> {});
        try {
            // Fail after publishing to exercise real registry redelivery.
            doAnswer(call -> {
                        call.callRealMethod();
                        throw new IllegalStateException("After publish");
                    })
                    .doCallRealMethod()
                    .when(fanout)
                    .publish(anyList(), any());
            scenario.publish(events.getFirst())
                    .andWaitForStateChange(() -> publications.countByStatus(Status.FAILED) == 1)
                    .andVerify(done -> assertThat(done).isTrue());
            var original = frames(json, first, "conversation.created", "groupCreated");
            assertThat(frames(json, second, "conversation.created", "groupCreated"))
                    .isEqualTo(original);
            failed.resubmit(ResubmissionOptions.defaults().withMinAge(java.time.Duration.ZERO));
            for (var queue : List.of(first, second))
                assertThat(frames(json, queue, "conversation.created", "groupCreated"))
                        .isEqualTo(original);
            for (var event : events.subList(1, events.size()))
                scenario.publish(event)
                        .andWaitForStateChange(
                                () -> publications.findIncompletePublications().isEmpty())
                        .andVerify(done -> assertThat(done).isTrue());
            var addition = frames(json, first, "membersAdded", "conversation.updated");
            assertThat(frames(json, second, "membersAdded", "conversation.updated"))
                    .isEqualTo(addition);
            assertThat(frames(json, third, "conversation.joined", "membersAdded")
                            .getLast())
                    .isEqualTo(addition.getFirst());
            var renamed = frames(json, first, "groupRenamed", "conversation.updated");
            for (var queue : List.of(second, third))
                assertThat(frames(json, queue, "groupRenamed", "conversation.updated"))
                        .isEqualTo(renamed);
            frames(json, first, "conversation.left");
            var handover = frames(json, second, "memberLeft", "creatorChanged", "conversation.updated");
            assertThat(frames(json, third, "memberLeft", "creatorChanged", "conversation.updated"))
                    .isEqualTo(handover);
            for (var queue : List.of(first, second, third))
                assertThat(queue.poll(300, TimeUnit.MILLISECONDS)).isNull();
        } finally {
            removeA.run();
            removeB.run();
            removeC.run();
        }
    }

    private List<String> frames(ObjectMapper json, LinkedBlockingQueue<ChannelFrame> queue, String... expected)
            throws InterruptedException {
        var ids = new ArrayList<String>();
        for (var type : expected) {
            var frame = queue.poll(3, TimeUnit.SECONDS);
            assertThat(frame).as(type).isNotNull();
            var event = json.readTree(frame.payload().asBytes());
            Protocol.validate(event);
            var actual = frame.type().wire();
            if (actual.equals("message.created"))
                actual = event.at("/data/message/system/type").asString();
            assertThat(actual).isEqualTo(type);
            ids.add(event.get("eventId").asString());
        }
        assertThat(ids).doesNotHaveDuplicates();
        return ids;
    }
}
