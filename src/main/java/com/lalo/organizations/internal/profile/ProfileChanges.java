package com.lalo.organizations.internal.profile;

import org.jspecify.annotations.Nullable;

public record ProfileChanges(
        @Nullable String fullName,
        @Nullable String displayName,
        @Nullable String timeZone,
        @Nullable String locale) {
    @Override
    public String toString() {
        return "ProfileChanges[<redacted>]";
    }
}
