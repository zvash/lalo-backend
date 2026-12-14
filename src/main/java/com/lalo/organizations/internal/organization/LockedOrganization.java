package com.lalo.organizations.internal.organization;

import java.util.UUID;

public record LockedOrganization(UUID id, String slug) {
    @Override
    public String toString() {
        return "LockedOrganization[<redacted>]";
    }
}
