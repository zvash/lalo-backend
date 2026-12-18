package com.lalo.chat.internal.group;

import com.lalo.chat.events.SystemEventType;
import com.lalo.shared.UserId;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** TRD 7.2: IDs, not display names. name only for GROUP_RENAMED (Q5 e). */
public record SystemEvent(
        SystemEventType type,
        @Nullable UserId actorId,
        List<UserId> userIds,
        @Nullable String name) {
    public SystemEvent {
        Objects.requireNonNull(type);
        userIds = List.copyOf(userIds);
        if ((type == SystemEventType.GROUP_RENAMED) != (name != null))
            throw new IllegalArgumentException("Only a rename stores a name");
    }

    /** TRD 9.3 API value, for example MEMBERS_ADDED → membersAdded (Q5 b). */
    public String apiType() {
        return switch (type) {
            case GROUP_CREATED -> "groupCreated";
            case MEMBERS_ADDED -> "membersAdded";
            case MEMBER_REMOVED -> "memberRemoved";
            case MEMBER_LEFT -> "memberLeft";
            case MEMBER_LEFT_ORGANIZATION -> "memberLeftOrganization";
            case CREATOR_CHANGED -> "creatorChanged";
            case GROUP_RENAMED -> "groupRenamed";
        };
    }

    @Override
    public String toString() {
        return "SystemEvent[type=" + type + ", users=" + userIds.size() + ", name=<redacted>]";
    }
}
