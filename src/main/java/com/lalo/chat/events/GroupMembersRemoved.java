package com.lalo.chat.events;

import com.lalo.shared.ConversationId;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** TRD 6.5. memberIds: the members after the change, read under the locks, ascending PostgreSQL order. */
public record GroupMembersRemoved(
        ConversationId conversationId,
        OrgId orgId,
        @Nullable UserId actorId,
        List<UserId> removedUserIds,
        GroupRemovalReason reason,
        @Nullable UserId newCreatorId,
        List<UserId> memberIds,
        List<SystemMessage> systemMessages,
        String name,
        @Nullable UserId creatorId,
        int memberCount) {
    public GroupMembersRemoved {
        Objects.requireNonNull(conversationId);
        Objects.requireNonNull(orgId);
        Objects.requireNonNull(name);
        if ((creatorId == null) != (memberCount == 0) || (newCreatorId != null && !newCreatorId.equals(creatorId)))
            throw new IllegalArgumentException("Invalid group creator");
        if (memberCount < memberIds.size()) throw new IllegalArgumentException("Invalid group member count");
        Objects.requireNonNull(reason);
        removedUserIds = List.copyOf(removedUserIds);
        memberIds = List.copyOf(memberIds);
        systemMessages = List.copyOf(systemMessages);
        if (removedUserIds.isEmpty() || systemMessages.isEmpty() || systemMessages.size() > 2)
            throw new IllegalArgumentException("Expected removed people and one or two system messages");
        if (removedUserIds.stream().anyMatch(memberIds::contains))
            throw new IllegalArgumentException("A removed person is still a member");
        if (newCreatorId != null && !memberIds.isEmpty() && !memberIds.contains(newCreatorId))
            throw new IllegalArgumentException("The new creator must be among eligible recipients when any remain");
        if ((reason == GroupRemovalReason.LEFT_ORGANIZATION) != (actorId == null))
            throw new IllegalArgumentException("Only an organization exit has no actor");
        if (reason == GroupRemovalReason.LEFT && !removedUserIds.equals(List.of(actorId)))
            throw new IllegalArgumentException("A person can only leave by themselves");

        var first = systemMessages.getFirst();
        var expected =
                switch (reason) {
                    case LEFT -> SystemEventType.MEMBER_LEFT;
                    case LEFT_ORGANIZATION -> SystemEventType.MEMBER_LEFT_ORGANIZATION;
                    case REMOVED_BY_CREATOR -> SystemEventType.MEMBER_REMOVED;
                };
        if (first.type() != expected
                || !Objects.equals(first.actorId(), actorId)
                || !first.userIds().equals(removedUserIds)
                || (newCreatorId != null) != (systemMessages.size() == 2))
            throw new IllegalArgumentException("Invalid departure");
        if (newCreatorId != null) {
            var next = systemMessages.getLast();
            if (removedUserIds.contains(newCreatorId)
                    || next.seq() != first.seq() + 1
                    || next.type() != SystemEventType.CREATOR_CHANGED
                    || next.actorId() != null
                    || !next.userIds().equals(List.of(newCreatorId)))
                throw new IllegalArgumentException("Invalid handover");
        }
    }

    @Override
    public String toString() {
        return "GroupMembersRemoved[conversationId=" + conversationId + "]";
    }
}
