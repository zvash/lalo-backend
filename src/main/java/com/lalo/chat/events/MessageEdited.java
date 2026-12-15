package com.lalo.chat.events;

import com.lalo.shared.ConversationId;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** TRD 6.5. participantIds were read under the conversation lock. Never log the body. */
public record MessageEdited(
        UUID messageId,
        ConversationId conversationId,
        OrgId orgId,
        long seq,
        int version,
        List<UserId> participantIds,
        String body,
        Instant editedAt) {
    public MessageEdited {
        Objects.requireNonNull(messageId);
        Objects.requireNonNull(conversationId);
        Objects.requireNonNull(orgId);
        Objects.requireNonNull(body);
        Objects.requireNonNull(editedAt);
        if (seq < 1 || version < 2) throw new IllegalArgumentException("Expected a positive sequence and version >= 2");
        participantIds = List.copyOf(participantIds);
    }

    @Override
    public String toString() {
        return "MessageEdited[messageId=" + messageId + ", conversationId=" + conversationId.value() + ", orgId="
                + orgId.value() + ", seq=" + seq + ", version=" + version + ", participants=" + participantIds.size()
                + ", body=<redacted>]";
    }
}
