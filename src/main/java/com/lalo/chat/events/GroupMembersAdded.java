package com.lalo.chat.events;

import com.lalo.shared.*;
import java.util.*;

public record GroupMembersAdded(
        ConversationId conversationId,
        OrgId orgId,
        UserId actorId,
        List<UserId> addedUserIds,
        List<UserId> memberIds,
        SystemMessage systemMessage) {
    public GroupMembersAdded {
        Objects.requireNonNull(conversationId);
        Objects.requireNonNull(orgId);
        memberIds = List.copyOf(memberIds);
        Objects.requireNonNull(actorId);
        addedUserIds = List.copyOf(addedUserIds);
        if (addedUserIds.isEmpty()
                || !memberIds.containsAll(addedUserIds)
                || systemMessage.type() != SystemEventType.MEMBERS_ADDED
                || !actorId.equals(systemMessage.actorId())
                || !addedUserIds.equals(systemMessage.userIds()))
            throw new IllegalArgumentException("Invalid group change");
    }

    @Override
    public String toString() {
        return "GroupMembersAdded[conversationId=" + conversationId + "]";
    }
}
