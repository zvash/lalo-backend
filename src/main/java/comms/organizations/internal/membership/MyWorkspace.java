package comms.organizations.internal.membership;

import comms.organizations.events.MemberRole;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record MyWorkspace(
        UUID workspaceId,
        UUID orgId,
        String organizationName,
        String name,
        String slug,
        MemberRole role,
        MemberRole organizationRole,
        String username,
        String fullName,
        @Nullable String displayName) {
    @Override
    public String toString() {
        return "MyWorkspace[redacted]";
    }
}
