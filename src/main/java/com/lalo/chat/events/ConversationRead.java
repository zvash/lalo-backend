package com.lalo.chat.events;

import com.lalo.shared.ConversationId;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.util.Objects;

/** Only the reader's devices may receive this position. */
public record ConversationRead(ConversationId conversationId, OrgId orgId, UserId userId, long lastReadSeq) {
    public ConversationRead {
        Objects.requireNonNull(conversationId);
        Objects.requireNonNull(orgId);
        Objects.requireNonNull(userId);
        if (lastReadSeq < 0) throw new IllegalArgumentException("Invalid read position");
    }
}
