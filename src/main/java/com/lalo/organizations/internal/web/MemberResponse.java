package com.lalo.organizations.internal.web;

import com.lalo.organizations.internal.membership.MemberView;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

record MemberResponse(
        UUID userId,
        String fullName,
        String displayName,

        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        @Nullable
        MemberDetailsResponse details) {
    @Override
    public String toString() {
        return "MemberResponse[<redacted>]";
    }

    static MemberResponse of(MemberView row, boolean details) {
        return new MemberResponse(
                row.userId(),
                row.fullName(),
                row.displayName(),
                details
                        ? new MemberDetailsResponse(
                                row.role(), row.status(), row.joinedAt(), row.endedAt(), row.email())
                        : null);
    }
}
