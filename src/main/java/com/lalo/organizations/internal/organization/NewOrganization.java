package com.lalo.organizations.internal.organization;

import org.jspecify.annotations.Nullable;

public record NewOrganization(
        String name, String slug, @Nullable String description) {
    @Override
    public String toString() {
        return "NewOrganization[<redacted>]";
    }
}
