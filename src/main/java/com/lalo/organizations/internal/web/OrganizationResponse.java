package com.lalo.organizations.internal.web;

import com.lalo.organizations.events.MemberRole;
import com.lalo.organizations.internal.organization.OrganizationView;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

record OrganizationResponse(
        UUID id, String name, String slug, @Nullable String description, Instant createdAt, MemberRole role) {
    @Override
    public String toString() {
        return "OrganizationResponse[<redacted>]";
    }

    static OrganizationResponse of(OrganizationView v) {
        return new OrganizationResponse(v.id(), v.name(), v.slug(), v.description(), v.createdAt(), v.role());
    }
}
