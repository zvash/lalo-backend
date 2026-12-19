package com.lalo.organizations.internal.web;

import com.lalo.organizations.internal.membership.MyOrganization;
import com.lalo.organizations.internal.profile.UserProfile;
import java.util.List;
import java.util.UUID;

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
                profile.displayName(),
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
