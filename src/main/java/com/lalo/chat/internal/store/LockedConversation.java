package com.lalo.chat.internal.store;

import com.lalo.chat.events.ConversationKind;
import java.util.UUID;

public record LockedConversation(UUID id, ConversationKind kind, long lastSeq, int memberCount) {}
