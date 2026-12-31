package comms.chat.internal.web;

import comms.chat.internal.group.GroupService;
import comms.shared.UserId;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@io.swagger.v3.oas.annotations.media.Schema(requiredProperties = {"added", "alreadyMembers", "memberCount", "seq"})
record AddMembersResponse(
        List<UUID> added,
        List<UUID> alreadyMembers,
        int memberCount,

        @Schema(
                types = {"integer", "null"},
                description = "Sequence of the system message. Null when nobody was added.")
        @Nullable
        Long seq) {
    static AddMembersResponse of(GroupService.Added a) {
        return new AddMembersResponse(
                a.added().stream().map(UserId::value).toList(),
                a.alreadyMembers().stream().map(UserId::value).toList(),
                a.memberCount(),
                a.seq());
    }
}
