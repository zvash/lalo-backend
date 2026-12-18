package com.lalo.chat.events;

import com.lalo.shared.ConversationId;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.util.List;
import java.util.Objects;

public record GroupMembersAdded(
        ConversationId conversationId,
        OrgId orgId,
        UserId actorId,
        List<UserId> addedUserIds,
        List<UserId> memberIds,
        SystemMessage systemMessage,
        String name,
        UserId creatorId,
        int memberCount) {
    public GroupMembersAdded {
        Objects.requireNonNull(conversationId);
        Objects.requireNonNull(orgId);
        Objects.requireNonNull(name);
        Objects.requireNonNull(creatorId);
        if (memberCount < memberIds.size() || memberCount == 0)
            throw new IllegalArgumentException("Invalid group member count");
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
