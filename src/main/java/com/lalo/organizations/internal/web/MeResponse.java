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
                        .map(m -> new MyMembershipResponse(m.id(), m.name(), m.slug(), m.role()))
                        .toList());
    }

    @Override
    public String toString() {
        return "MeResponse[userId=" + userId + "]";
    }
}
