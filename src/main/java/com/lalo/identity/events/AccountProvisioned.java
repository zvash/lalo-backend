package com.lalo.identity.events;

import com.lalo.shared.UserId;
import org.jspecify.annotations.Nullable;

/** Organizations creates the profile synchronously in the publisher's transaction. */
public record AccountProvisioned(
        UserId userId,
        String email,
        String fullName,
        @Nullable String locale) {
    @Override
    public String toString() {
        return "AccountProvisioned[userId=" + userId.value() + "]";
    }
}
