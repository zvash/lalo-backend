package comms.organizations.internal.web;

import comms.organizations.events.MemberRole;
import comms.organizations.internal.organization.OrganizationView;
import comms.shared.NameDocs;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@io.swagger.v3.oas.annotations.media.Schema(
        requiredProperties = {"createdAt", "description", "id", "name", "nickname", "role", "slug", "username"})
record OrganizationResponse(
        UUID id,
        String name,
        String slug,
        @Schema(types = {"string", "null"}) @Nullable String description,
        Instant createdAt,
        MemberRole role,
        String username,

        @io.swagger.v3.oas.annotations.media.Schema(
                types = {"string", "null"},
                description = NameDocs.NICKNAME)
        @org.jspecify.annotations.Nullable
        String nickname) {
    @Override
    public String toString() {
        return "OrganizationResponse[<redacted>]";
    }

    static OrganizationResponse of(OrganizationView v) {
        return new OrganizationResponse(
                v.id(), v.name(), v.slug(), v.description(), v.createdAt(), v.role(), v.username(), v.nickname());
    }
}
