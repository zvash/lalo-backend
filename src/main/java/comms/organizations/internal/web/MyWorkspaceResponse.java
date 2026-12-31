package comms.organizations.internal.web;

import comms.organizations.events.MemberRole;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@io.swagger.v3.oas.annotations.media.Schema(
        requiredProperties = {
            "workspaceId",
            "orgId",
            "organizationName",
            "name",
            "slug",
            "role",
            "organizationRole",
            "username",
            "fullName",
            "displayName"
        })
record MyWorkspaceResponse(
        UUID workspaceId,
        UUID orgId,
        String organizationName,
        String name,
        String slug,
        MemberRole role,
        MemberRole organizationRole,
        String username,
        String fullName,
        @Schema(types = {"string", "null"}) @Nullable String displayName) {
    @Override
    public String toString() {
        return "MyWorkspaceResponse[<redacted>]";
    }
}
