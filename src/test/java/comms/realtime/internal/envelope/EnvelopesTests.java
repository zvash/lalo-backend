package comms.realtime.internal.envelope;

import static comms.chat.events.SystemEventType.*;
import static comms.realtime.internal.envelope.EventType.*;
import static org.assertj.core.api.Assertions.assertThat;

import comms.chat.events.*;
import comms.shared.*;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class EnvelopesTests {
    private final JsonMapper json = new JsonMapper();
    private final Instant at = Instant.parse("2026-12-16T00:00:00Z");
    private final Envelopes frames = new Envelopes(Clock.fixed(at.plusSeconds(5), ZoneOffset.UTC));
    private final ConversationId group = new ConversationId(UUID.randomUUID());
    private final UUID id = group.value();
    private final WorkspaceId org = new WorkspaceId(UUID.randomUUID());
    private final UserId creator = new UserId(UUID.randomUUID());
    private final UserId peer = new UserId(UUID.randomUUID());
    private final List<UserId> people = List.of(creator, peer);
    private final String name = "private group";

    private JsonNode check(Supplier<Envelope<?>> build, EventType type, UUID eventId) {
        var frame = build.get();
        assertThat(build.get()).isEqualTo(frame);
        assertThat(frame.type()).isEqualTo(type.wire());
        assertThat(frame.eventId()).isEqualTo(eventId);
        assertThat(frame.workspaceId()).isEqualTo(org.value());
        assertThat(frame.occurredAt()).isEqualTo(at);
        assertThat(frame.toString()).doesNotContain(name);
        var data = json.valueToTree(frame.data());
        assertThat(data.get("conversationId").asString()).isEqualTo(id.toString());
        return data;
    }

    @Test
    void creationAndAdmission() {
        var created = new SystemMessage(UUID.randomUUID(), 1, GROUP_CREATED, creator, List.of(peer), null, at);
        var groupEvent =
                new ConversationCreated(group, org, ConversationKind.GROUP, name, creator, people, created, at);
        var data = check(() -> frames.created(groupEvent), CREATED, EventIds.of(CREATED, id));
        assertThat(data.get("kind").asString()).isEqualTo("GROUP");
        assertThat(data.get("name").asString()).isEqualTo(name);
        assertThat(data.get("creatorId").asString()).isEqualTo(creator.value().toString());
        assertThat(data.get("memberIds")).isEqualTo(json.valueToTree(List.of(creator.value(), peer.value())));
        assertThat(data.get("createdAt").asString()).isEqualTo(at.toString());
        var message = new SystemMessage(UUID.randomUUID(), 2, MEMBERS_ADDED, creator, List.of(peer), null, at);
        var added = new GroupMembersAdded(group, org, creator, List.of(peer), people, message, name, creator, 3);
        var joined = check(() -> frames.joined(added), JOINED, EventIds.of(JOINED, id, 2));
        assertThat(joined.get("kind").asString()).isEqualTo("GROUP");
        assertThat(joined.get("joinedAt").asString()).isEqualTo(at.toString());
        summary(joined, creator, 3, 2);
        summary(check(() -> frames.updated(added), UPDATED, EventIds.of(UPDATED, id, 2)), creator, 3, 2);
    }

    private void summary(JsonNode data, UserId owner, int count, long seq) {
        assertThat(data.get("name").asString()).isEqualTo(name);
        assertThat(data.get("creatorId").asString()).isEqualTo(owner.value().toString());
        assertThat(data.get("memberCount").asInt()).isEqualTo(count);
        assertThat(data.get("seq").asLong()).isEqualTo(seq);
    }

    @Test
    void handoverUsesLastSequenceForBothIds() {
        var left = new SystemMessage(UUID.randomUUID(), 3, MEMBER_LEFT, creator, List.of(creator), null, at);
        var promoted = new SystemMessage(UUID.randomUUID(), 4, CREATOR_CHANGED, null, List.of(peer), null, at);
        var removed = new GroupMembersRemoved(
                group,
                org,
                creator,
                List.of(creator),
                GroupRemovalReason.LEFT,
                peer,
                List.of(peer),
                List.of(left, promoted),
                name,
                peer,
                1);
        var data = check(() -> frames.left(removed), LEFT, EventIds.of(LEFT, id, 4));
        assertThat(data.get("seq").asLong()).isEqualTo(3);
        assertThat(data.get("reason").asString()).isEqualTo("left");
        summary(check(() -> frames.updated(removed), UPDATED, EventIds.of(UPDATED, id, 4)), peer, 1, 4);
    }

    @Test
    void renameAndSystemMessage() {
        var message = new SystemMessage(UUID.randomUUID(), 5, GROUP_RENAMED, creator, List.of(), name, at);
        var rename = new GroupUpdated(group, org, name, creator, people, message, 2);
        summary(check(() -> frames.updated(rename), UPDATED, EventIds.of(UPDATED, id, 5)), creator, 2, 5);
        var data = check(
                        () -> frames.systemPosted(org, group, message),
                        POSTED,
                        EventIds.of(POSTED, message.messageId(), 1))
                .get("message");
        assertThat(data.get("id").asString()).isEqualTo(message.messageId().toString());
        assertThat(data.get("seq").asLong()).isEqualTo(5);
        assertThat(data.get("version").asInt()).isOne();
        assertThat(data.get("kind").asString()).isEqualTo("SYSTEM");
        assertThat(data.get("createdAt").asString()).isEqualTo(at.toString());
        for (var field : List.of("senderId", "text", "editedAt", "deletedAt"))
            assertThat(data.get(field).isNull()).isTrue();
        var system = data.get("system");
        assertThat(system.get("type").asString()).isEqualTo("groupRenamed");
        assertThat(system.get("name").asString()).isEqualTo(name);
        assertThat(system.get("actorId").asString()).isEqualTo(creator.value().toString());
        assertThat(system.get("userIds").size()).isZero();
    }
}
