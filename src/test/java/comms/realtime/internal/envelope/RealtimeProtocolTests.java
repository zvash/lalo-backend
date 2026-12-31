package comms.realtime.internal.envelope;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import comms.chat.events.*;
import comms.shared.*;
import fixture.realtime.Protocol;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

class RealtimeProtocolTests {
    private final JsonMapper json = new JsonMapper();
    private final Instant now = Instant.parse("2026-12-16T00:00:00Z");
    private final Envelopes frames = new Envelopes(Clock.fixed(now, ZoneOffset.UTC));
    private final ConversationId dm = new ConversationId(UUID.randomUUID());
    private final WorkspaceId org = new WorkspaceId(UUID.randomUUID());
    private final UserId user = new UserId(UUID.randomUUID());
    private final List<UserId> people = List.of(user, new UserId(UUID.randomUUID()));

    @Test
    void stableWireKey() {
        assertThat(EventIds.of(EventType.EDITED, UUID.fromString("01234567-89ab-cdef-0123-456789abcdef"), 12))
                .isEqualTo(UUID.fromString("998dc156-a649-8932-8c94-b41989f70882"));
    }

    @Test
    void samples() {
        var id = UUID.randomUUID();
        var posted = new MessagePosted(id, dm, org, 1, 1, user, people, "secret", now);
        var read = new ConversationRead(dm, org, user, Long.MAX_VALUE);
        var samples = List.of(
                frames.posted(posted),
                frames.edited(new MessageEdited(id, dm, org, 1, 2, people, "secret", now)),
                frames.deleted(new MessageDeleted(id, dm, org, 1, 3, people, now)),
                frames.created(
                        new ConversationCreated(dm, org, ConversationKind.DIRECT, null, user, people, null, now)),
                frames.read(read));
        for (var event : samples) {
            assertThat(event.eventId().version()).isEqualTo(8);
            assertThat(event.eventId().variant()).isEqualTo(2);
            assertThat(event.toString()).doesNotContain("secret");
            Protocol.validate(json.valueToTree(event));
        }
        assertThat(samples).extracting(Envelope::eventId).doesNotHaveDuplicates();
        assertThat(frames.posted(posted)).isEqualTo(samples.getFirst());
        assertThat(new Envelopes(Clock.systemUTC()).read(read).eventId())
                .isEqualTo(samples.getLast().eventId());
        Protocol.validate(json.valueToTree(
                new Envelope<>("session.ready", UUID.randomUUID(), null, now, new Envelope.Ready(25000, List.of()))));
    }

    @Test
    void groupFrames() {
        var group = new ConversationId(UUID.randomUUID());
        var peers = List.of(people.getLast());
        var created = new SystemMessage(UUID.randomUUID(), 1, SystemEventType.GROUP_CREATED, user, peers, null, now);
        var creation = new ConversationCreated(group, org, ConversationKind.GROUP, "Team", user, people, created, now);
        var added = new SystemMessage(UUID.randomUUID(), 2, SystemEventType.MEMBERS_ADDED, user, peers, null, now);
        var addition = new GroupMembersAdded(group, org, user, peers, people, added, "Team", user, 2);
        var exit =
                new SystemMessage(UUID.randomUUID(), 3, SystemEventType.MEMBER_LEFT_WORKSPACE, null, peers, null, now);
        var removal = new GroupMembersRemoved(
                group,
                org,
                null,
                peers,
                GroupRemovalReason.LEFT_WORKSPACE,
                null,
                List.of(user),
                List.of(exit),
                "Team",
                user,
                1);
        var rename =
                new SystemMessage(UUID.randomUUID(), 4, SystemEventType.GROUP_RENAMED, user, List.of(), "New", now);
        var update = new GroupUpdated(group, org, "New", user, List.of(user), rename, 1);
        for (var event : List.of(
                frames.created(creation),
                frames.joined(addition),
                frames.updated(addition),
                frames.left(removal),
                frames.updated(removal),
                frames.updated(update))) {
            Protocol.validate(json.valueToTree(event));
        }
        for (var message : List.of(created, added, exit, rename)) {
            Protocol.validate(json.valueToTree(frames.systemPosted(org, group, message)));
        }

        var missingName = json.valueToTree(frames.created(creation));
        ((ObjectNode) missingName.get("data")).remove("name");
        assertThatThrownBy(() -> Protocol.validate(missingName)).isInstanceOf(AssertionError.class);
        var withText = json.valueToTree(frames.systemPosted(org, group, created));
        ((ObjectNode) withText.at("/data/message")).put("text", "unexpected");
        assertThatThrownBy(() -> Protocol.validate(withText)).isInstanceOf(AssertionError.class);
    }

    private record Legacy(
            ConversationId conversationId,
            WorkspaceId workspaceId,
            ConversationKind kind,
            String name,
            UserId creatorId,
            List<UserId> memberIds,
            SystemMessage systemMessage) {}

    @Test
    void compatibleConversationTime() {
        var old = new Legacy(dm, org, ConversationKind.DIRECT, null, user, people, null);
        var current = new ConversationCreated(
                dm, org, ConversationKind.DIRECT, null, user, people, null, now.minusSeconds(5));
        assertThat(json.convertValue(current, Legacy.class)).isEqualTo(old);
        assertThat(frames.created(current).occurredAt()).isEqualTo(current.createdAt());
        assertThat(frames.created(json.convertValue(old, ConversationCreated.class))
                        .occurredAt())
                .isEqualTo(now);
    }
}
