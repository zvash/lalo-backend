package com.lalo.organizations.internal.web;

import com.lalo.organizations.MemberName;
import com.lalo.shared.NameDocs;
import com.lalo.shared.UserId;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

record MemberNamesResponse(
        UUID userId,
        String username,

        @Schema(
                types = {"string", "null"},
                description = NameDocs.NICKNAME)
        @Nullable
        String nickname) {
    static MemberNamesResponse of(UserId user, MemberName names) {
        return new MemberNamesResponse(user.value(), names.username(), names.nickname());
    }

    @Override
    public String toString() {
        return "MemberNamesResponse[redacted]";
    }
}
