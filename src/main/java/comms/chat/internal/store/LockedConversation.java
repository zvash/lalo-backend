package comms.chat.internal.store;

import comms.chat.events.ConversationKind;
import java.util.UUID;

public record LockedConversation(UUID id, ConversationKind kind, long lastSeq, int memberCount) {}
