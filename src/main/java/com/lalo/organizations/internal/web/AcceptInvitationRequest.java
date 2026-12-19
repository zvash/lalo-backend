package com.lalo.organizations.internal.web;

import com.lalo.organizations.internal.membership.Usernames;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import org.jspecify.annotations.Nullable;

record AcceptInvitationRequest(
        @Schema(
                types = {"string", "null"},
                minLength = 3,
                maxLength = 32,
                description =
                        "Optional. Use letters a-z and digits with single dots, underscores or hyphens between them. If omitted, we keep your stored username or generate one.")
        @Nullable
        @Size(min = 3, max = 32)
        @Pattern(regexp = Usernames.PATTERN)
        String username) {
    AcceptInvitationRequest {
        username = Usernames.normalize(username);
    }

    @Override
    public String toString() {
        return "AcceptInvitationRequest[redacted]";
    }
}
