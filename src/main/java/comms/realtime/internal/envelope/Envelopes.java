package comms.realtime.internal.envelope;

import static comms.realtime.internal.envelope.EventType.*;

import comms.chat.events.*;
import comms.shared.ConversationId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public final class Envelopes {
    private final Clock clock;

    public Envelopes(Clock clock) {
        this.clock = clock;
    }

    private record Message(UUID conversationId, Object message) {}

    private record Posted(
            UUID id,
            long seq,
            long previousSeq,
            int version,
            String kind,
            UUID senderId,
            String text,
            Instant createdAt,
            @Nullable Instant editedAt,
            @Nullable Instant deletedAt) {
        @Override
        public String toString() {
            return "Posted[id=" + id + "]";
        }
    }

    private record Edited(UUID id, long seq, int version, String text, Instant editedAt) {
        @Override
        public String toString() {
            return "Edited[id=" + id + "]";
        }
    }

    private record Deleted(UUID id, long seq, int version, Instant deletedAt) {}

    private record Created(
            UUID conversationId, ConversationKind kind, UUID creatorId, List<UUID> memberIds, Instant createdAt) {}

    private record GroupCreated(
            UUID conversationId,
            ConversationKind kind,
            String name,
            UUID creatorId,
            List<UUID> memberIds,
            Instant createdAt) {
        @Override
        public String toString() {
            return "GroupCreated[conversationId=" + conversationId + "]";
        }
    }

    private record Joined(
            UUID conversationId,
            ConversationKind kind,
            String name,
            UUID creatorId,
            int memberCount,
            long seq,
            Instant joinedAt) {
        @Override
        public String toString() {
            return "Joined[conversationId=" + conversationId + "]";
        }
    }

    private record Left(UUID conversationId, String reason, long seq) {}

    private record Updated(
            UUID conversationId, String name, @Nullable UUID creatorId, int memberCount, long seq) {
        @Override
        public String toString() {
            return "Updated[conversationId=" + conversationId + "]";
        }
    }

    private record SystemPosted(
            UUID id,
            long seq,
            long previousSeq,
            int version,
            String kind,
            @Nullable UUID senderId,
            @Nullable String text,
            SystemData system,
            Instant createdAt,
            @Nullable Instant editedAt,
            @Nullable Instant deletedAt) {}

    private record SystemData(
            String type,
            @Nullable UUID actorId,
            List<UUID> userIds,
            @Nullable String name) {
        @Override
        public String toString() {
            return "SystemData[type=" + type + "]";
        }
    }

    private record Read(UUID conversationId, long lastReadSeq) {}

    public Envelope<?> posted(MessagePosted e) {
        var message = new Posted(
                e.messageId(),
                e.seq(),
                e.seq() - 1,
                e.version(),
                "USER",
                e.senderId().value(),
                e.body(),
                e.createdAt(),
                null,
                null);
        return new Envelope<>(
                POSTED.wire(),
                EventIds.of(POSTED, e.messageId(), e.version()),
                e.workspaceId().value(),
                e.createdAt(),
                new Message(e.conversationId().value(), message));
    }

    public Envelope<?> edited(MessageEdited e) {
        var message = new Edited(e.messageId(), e.seq(), e.version(), e.body(), e.editedAt());
        return new Envelope<>(
                EDITED.wire(),
                EventIds.of(EDITED, e.messageId(), e.version()),
                e.workspaceId().value(),
                e.editedAt(),
                new Message(e.conversationId().value(), message));
    }

    public Envelope<?> deleted(MessageDeleted e) {
        var message = new Deleted(e.messageId(), e.seq(), e.version(), e.deletedAt());
        return new Envelope<>(
                DELETED.wire(),
                EventIds.of(DELETED, e.messageId(), e.version()),
                e.workspaceId().value(),
                e.deletedAt(),
                new Message(e.conversationId().value(), message));
    }

    public Envelope<?> created(ConversationCreated e) {
        if (e.kind() == ConversationKind.GROUP) {
            var id = e.conversationId().value();
            var at = e.systemMessage().createdAt();
            return new Envelope<>(
                    CREATED.wire(),
                    EventIds.of(CREATED, id),
                    e.workspaceId().value(),
                    at,
                    new GroupCreated(
                            id,
                            e.kind(),
                            e.name(),
                            e.creatorId().value(),
                            e.memberIds().stream().map(UserId::value).toList(),
                            at));
        }
        var time = e.createdAt() == null ? clock.instant() : e.createdAt();
        var id = e.conversationId().value();
        return new Envelope<>(
                CREATED.wire(),
                EventIds.of(CREATED, id),
                e.workspaceId().value(),
                time,
                new Created(
                        id,
                        e.kind(),
                        e.creatorId().value(),
                        e.memberIds().stream().map(UserId::value).toList(),
                        time));
    }

    public Envelope<?> joined(GroupMembersAdded e) {
        var id = e.conversationId().value();
        var message = e.systemMessage();
        return new Envelope<>(
                JOINED.wire(),
                EventIds.of(JOINED, id, message.seq()),
                e.workspaceId().value(),
                message.createdAt(),
                new Joined(
                        id,
                        ConversationKind.GROUP,
                        e.name(),
                        e.creatorId().value(),
                        e.memberCount(),
                        message.seq(),
                        message.createdAt()));
    }

    public Envelope<?> left(GroupMembersRemoved e) {
        var id = e.conversationId().value();
        var departure = e.systemMessages().getFirst();
        var reason =
                switch (e.reason()) {
                    case LEFT -> "left";
                    case LEFT_WORKSPACE -> "leftWorkspace";
                    case REMOVED_BY_CREATOR -> "removed";
                };
        return new Envelope<>(
                LEFT.wire(),
                EventIds.of(LEFT, id, e.systemMessages().getLast().seq()),
                e.workspaceId().value(),
                departure.createdAt(),
                new Left(id, reason, departure.seq()));
    }

    public Envelope<?> updated(GroupMembersAdded e) {
        return updated(
                e.workspaceId(), e.conversationId(), e.name(), e.creatorId(), e.memberCount(), e.systemMessage());
    }

    public Envelope<?> updated(GroupMembersRemoved e) {
        return updated(
                e.workspaceId(),
                e.conversationId(),
                e.name(),
                e.creatorId(),
                e.memberCount(),
                e.systemMessages().getLast());
    }

    public Envelope<?> updated(GroupUpdated e) {
        return updated(
                e.workspaceId(), e.conversationId(), e.name(), e.creatorId(), e.memberCount(), e.systemMessage());
    }

    private Envelope<?> updated(
            WorkspaceId workspace,
            ConversationId conversation,
            String name,
            @Nullable UserId creator,
            int count,
            SystemMessage message) {
        var id = conversation.value();
        return new Envelope<>(
                UPDATED.wire(),
                EventIds.of(UPDATED, id, message.seq()),
                workspace.value(),
                message.createdAt(),
                new Updated(id, name, creator == null ? null : creator.value(), count, message.seq()));
    }

    public Envelope<?> systemPosted(WorkspaceId workspace, ConversationId conversation, SystemMessage message) {
        var system = new SystemData(
                message.type().apiName(),
                message.actorId() == null ? null : message.actorId().value(),
                message.userIds().stream().map(UserId::value).toList(),
                message.name());
        var posted = new SystemPosted(
                message.messageId(),
                message.seq(),
                message.seq() - 1,
                1,
                "SYSTEM",
                null,
                null,
                system,
                message.createdAt(),
                null,
                null);
        return new Envelope<>(
                POSTED.wire(),
                EventIds.of(POSTED, message.messageId(), 1),
                workspace.value(),
                message.createdAt(),
                new Message(conversation.value(), posted));
    }

    public Envelope<?> read(ConversationRead e) {
        var id = e.conversationId().value();
        return new Envelope<>(
                READ.wire(),
                EventIds.of(READ, id, e.userId().value(), e.lastReadSeq()),
                e.workspaceId().value(),
                clock.instant(),
                new Read(id, e.lastReadSeq()));
    }
}
