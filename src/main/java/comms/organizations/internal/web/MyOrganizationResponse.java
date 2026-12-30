package comms.organizations.internal.web;

import comms.organizations.events.MemberRole;
import java.time.Instant;
import java.util.UUID;

record MyOrganizationResponse(UUID id, String name, String slug, MemberRole role, Instant joinedAt) {
    @Override
    public String toString() {
        return "MyOrganizationResponse[<redacted>]";
    }
}
