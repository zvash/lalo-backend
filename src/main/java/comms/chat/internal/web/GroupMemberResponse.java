package comms.chat.internal.web;

import comms.chat.internal.conversation.Person;
import comms.chat.internal.group.GroupMembers;
import comms.chat.internal.group.GroupRole;
import comms.shared.NameDocs;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@io.swagger.v3.oas.annotations.media.Schema(
        requiredProperties = {"joinedAt", "nickname", "role", "status", "userId", "username"})
record GroupMemberResponse(
        UUID userId,
        @Schema(types = {"string", "null"}) @Nullable String username,

        @Schema(
                types = {"string", "null"},
                description = NameDocs.NICKNAME)
        @Nullable
        String nickname,

        Person.Status status,
        GroupRole role,
        java.time.Instant joinedAt) {
    static GroupMemberResponse of(GroupMembers.Entry e) {
        var p = e.person();
        return new GroupMemberResponse(
                p.userId().value(), p.username(), p.nickname(), p.status(), e.role(), e.joinedAt());
    }

    @Override
    public String toString() {
        return "GroupMemberResponse[userId=" + userId + "]";
    }
}
