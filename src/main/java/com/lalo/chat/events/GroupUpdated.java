package com.lalo.chat.events;

import com.lalo.shared.ConversationId;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.util.List;
import java.util.Objects;

public record GroupUpdated(
        ConversationId conversationId,
        OrgId orgId,
        String name,
        UserId creatorId,
        List<UserId> memberIds,
        SystemMessage systemMessage,
        int memberCount) {
    public GroupUpdated {
        Objects.requireNonNull(conversationId);
        Objects.requireNonNull(orgId);
        if (memberCount < memberIds.size() || memberCount == 0)
            throw new IllegalArgumentException("Invalid group member count");
        memberIds = List.copyOf(memberIds);
        Objects.requireNonNull(creatorId);
        Objects.requireNonNull(name);
        if (systemMessage.type() != SystemEventType.GROUP_RENAMED
                || !name.equals(systemMessage.name())
                || !creatorId.equals(systemMessage.actorId()))
            throw new IllegalArgumentException("Invalid group change");
    }

    @Override
    public String toString() {
        return "GroupUpdated[conversationId=" + conversationId + "]";
    }
}
