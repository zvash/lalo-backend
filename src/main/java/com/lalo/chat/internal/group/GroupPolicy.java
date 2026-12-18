package com.lalo.chat.internal.group;

import com.lalo.chat.events.*;
import com.lalo.shared.*;
import java.util.*;
import org.jspecify.annotations.Nullable;

/** PRD 8.1. Run inside the transaction after the conversation lock. Takes no organization role (GRP-16). */
final class GroupPolicy {
    enum Decision {
        ALLOWED,
        HIDDEN,
        NOT_GROUP_CREATOR,
        REMOVED_BY_CREATOR
    }

    static Decision decide(GroupAction action, @Nullable GroupRole caller) {
        if (caller == null) return Decision.HIDDEN; // not in the group: 404 CONVERSATION_NOT_FOUND
        if (caller == GroupRole.CREATOR) return Decision.ALLOWED;
        return switch (action) {
            case REMOVE, RENAME -> Decision.NOT_GROUP_CREATOR;
            case ADD_BACK_REMOVED -> Decision.REMOVED_BY_CREATOR;
            case READ, SEND, CHANGE_OWN_MESSAGE, ADD, LEAVE -> Decision.ALLOWED;
        };
    }
}
