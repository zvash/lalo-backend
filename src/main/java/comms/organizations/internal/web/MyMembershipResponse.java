package comms.organizations.internal.web;

import comms.organizations.events.MemberRole;
import comms.shared.NameDocs;
import java.util.UUID;

record MyMembershipResponse(
        UUID orgId,
        String name,
        String slug,
        MemberRole role,
        String username,

        @io.swagger.v3.oas.annotations.media.Schema(
                types = {"string", "null"},
                description = NameDocs.NICKNAME)
        @org.jspecify.annotations.Nullable
        String nickname) {
    @Override
    public String toString() {
        return "MyMembershipResponse[<redacted>]";
    }
}
