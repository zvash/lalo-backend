package com.lalo.organizations.internal.web;

import com.lalo.organizations.events.MemberRole;
import com.lalo.organizations.internal.organization.OrganizationView;
import com.lalo.shared.NameDocs;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

record OrganizationResponse(
        UUID id,
        String name,
        String slug,
        @Schema(types = {"string", "null"}) @Nullable String description,
        Instant createdAt,
        MemberRole role,
        String username,

        @io.swagger.v3.oas.annotations.media.Schema(
                types = {"string", "null"},
                description = NameDocs.NICKNAME)
        @org.jspecify.annotations.Nullable
        String nickname) {
    @Override
    public String toString() {
        return "OrganizationResponse[<redacted>]";
    }

    static OrganizationResponse of(OrganizationView v) {
        return new OrganizationResponse(
                v.id(), v.name(), v.slug(), v.description(), v.createdAt(), v.role(), v.username(), v.nickname());
    }
}
