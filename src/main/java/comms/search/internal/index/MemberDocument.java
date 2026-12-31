package comms.search.internal.index;

import comms.organizations.DirectoryMember;
import comms.shared.WorkspaceId;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** TRD 11.1. Membership names and email only. Never add profile names (ORG-19). */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record MemberDocument(
        UUID workspaceId,
        UUID userId,
        String role,
        String username,
        @Nullable String nickname,
        String email,
        Instant joinedAt)
        implements IndexDocument {
    public static MemberDocument of(WorkspaceId workspace, DirectoryMember member) {
        return new MemberDocument(
                workspace.value(),
                member.userId().value(),
                member.role().name(),
                member.username(),
                member.nickname(),
                member.email(),
                member.joinedAt());
    }

    @Override
    public String toString() {
        return "MemberDocument[workspaceId=" + workspaceId + ", userId=" + userId + "]";
    }
}
