package comms.organizations.internal.web;

import comms.organizations.internal.membership.MyOrganization;
import comms.organizations.internal.profile.UserProfile;
import java.util.List;
import java.util.UUID;

@io.swagger.v3.oas.annotations.media.Schema(
        requiredProperties = {"displayName", "email", "fullName", "locale", "memberships", "timeZone", "userId"})
record MeResponse(
        UUID userId,
        String email,
        String fullName,
        String displayName,
        String timeZone,

        @io.swagger.v3.oas.annotations.media.Schema(
                description =
                        "A BCP 47 language tag stored for later use. Phase 1 apps and backend text are English for every value.")
        String locale,

        List<MyMembershipResponse> memberships) {
    static MeResponse of(UserProfile profile, List<MyOrganization> memberships) {
        return new MeResponse(
                profile.userId(),
                profile.email(),
                profile.fullName(),
                profile.fullName(), // PR 6 compatibility field
                profile.timeZone(),
                profile.locale(),
                memberships.stream()
                        .map(m -> new MyMembershipResponse(
                                m.id(), m.name(), m.slug(), m.role(), m.username(), m.nickname()))
                        .toList());
    }

    @Override
    public String toString() {
        return "MeResponse[userId=" + userId + "]";
    }
}
