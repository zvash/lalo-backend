package com.lalo.organizations.events;

import com.lalo.shared.UserId;
import java.util.Objects;

/** TRD 6.5. The profile email changed. Names never publish this event (ORG-19). Never log the email. */
public record UserProfileChanged(UserId userId, String email, long profileVersion) {
    public UserProfileChanged {
        Objects.requireNonNull(userId);
        Objects.requireNonNull(email);
        if (profileVersion < 1) throw new IllegalArgumentException("Expected a positive profile version");
    }

    @Override
    public String toString() {
        return "UserProfileChanged[userId=" + userId.value() + ", profileVersion=" + profileVersion + "]";
    }
}
