package comms.chat.events;

import comms.shared.ConversationId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.util.List;
import java.util.Objects;

public record GroupMembersAdded(
        ConversationId conversationId,
        WorkspaceId workspaceId,
        UserId actorId,
        List<UserId> addedUserIds,
        List<UserId> memberIds,
        SystemMessage systemMessage,
        String name,
        UserId creatorId,
        int memberCount) {
    public GroupMembersAdded {
        Objects.requireNonNull(conversationId);
        Objects.requireNonNull(workspaceId);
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
