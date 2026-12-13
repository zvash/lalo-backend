package com.lalo.organizations.internal.web;

import com.lalo.organizations.internal.profile.UserProfile;
import java.util.UUID;

record MeResponse(UUID userId, String email, String fullName, String displayName, String timeZone, String locale) {
    static MeResponse of(UserProfile profile) {
        return new MeResponse(
                profile.userId(),
                profile.email(),
                profile.fullName(),
                profile.displayName(),
                profile.timeZone(),
                profile.locale());
    }

    @Override
    public String toString() {
        return "MeResponse[userId=" + userId + "]";
    }
}
