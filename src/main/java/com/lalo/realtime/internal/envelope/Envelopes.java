package com.lalo.realtime.internal.envelope;

import static com.lalo.realtime.internal.envelope.EventType.*;

import com.lalo.chat.events.*;
import com.lalo.shared.UserId;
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

    private record Read(UUID conversationId, long lastReadSeq) {}

    public Envelope<?> posted(MessagePosted e) {
        var message = new Posted(
                e.messageId(), e.seq(), e.version(), "USER", e.senderId().value(), e.body(), e.createdAt(), null, null);
        return new Envelope<>(
                POSTED.wire(),
                EventIds.of(POSTED, e.messageId(), e.version()),
                e.orgId().value(),
                e.createdAt(),
                new Message(e.conversationId().value(), message));
    }

    public Envelope<?> edited(MessageEdited e) {
        var message = new Edited(e.messageId(), e.seq(), e.version(), e.body(), e.editedAt());
        return new Envelope<>(
                EDITED.wire(),
                EventIds.of(EDITED, e.messageId(), e.version()),
                e.orgId().value(),
                e.editedAt(),
                new Message(e.conversationId().value(), message));
    }

    public Envelope<?> deleted(MessageDeleted e) {
        var message = new Deleted(e.messageId(), e.seq(), e.version(), e.deletedAt());
        return new Envelope<>(
                DELETED.wire(),
                EventIds.of(DELETED, e.messageId(), e.version()),
                e.orgId().value(),
                e.deletedAt(),
                new Message(e.conversationId().value(), message));
    }

    public Envelope<?> created(ConversationCreated e) {
        var time = e.createdAt() == null ? clock.instant() : e.createdAt();
        var id = e.conversationId().value();
        return new Envelope<>(
                CREATED.wire(),
                EventIds.of(CREATED, id),
                e.orgId().value(),
                time,
                new Created(
                        id,
                        e.kind(),
                        e.creatorId().value(),
                        e.memberIds().stream().map(UserId::value).toList(),
                        time));
    }

    public Envelope<?> read(ConversationRead e) {
        var id = e.conversationId().value();
        return new Envelope<>(
                READ.wire(),
                EventIds.of(READ, id, e.userId().value(), e.lastReadSeq()),
                e.orgId().value(),
                clock.instant(),
                new Read(id, e.lastReadSeq()));
    }
}
