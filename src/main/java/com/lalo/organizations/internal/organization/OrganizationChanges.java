package com.lalo.organizations.internal.organization;

import org.jspecify.annotations.Nullable;

public record OrganizationChanges(
        @Nullable String name,
        @Nullable String slug,
        @Nullable String description) {
    @Override
    public String toString() {
        return "OrganizationChanges[<redacted>]";
    }
}
