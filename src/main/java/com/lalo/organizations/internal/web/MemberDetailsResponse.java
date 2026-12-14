package com.lalo.organizations.internal.web;

import com.lalo.organizations.events.MemberRole;
import com.lalo.organizations.internal.membership.MemberStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

record MemberDetailsResponse(
        MemberRole role,
        MemberStatus status,
        Instant joinedAt,
        @Schema(types = {"string", "null"}) @Nullable Instant endedAt,
        String email) {
    @Override
    public String toString() {
        return "MemberDetailsResponse[<redacted>]";
    }
}
