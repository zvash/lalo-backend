package com.lalo.organizations.internal.web;

import com.lalo.organizations.internal.membership.*;
import com.lalo.shared.*;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import org.jspecify.annotations.Nullable;

@Schema(description = "Missing and null fields stay unchanged. An empty or blank nickname removes it.")
record UpdateOwnNamesRequest(
        @Schema(
                types = {"string", "null"},
                minLength = 3,
                maxLength = 32)
        @Nullable
        @Size(min = 3, max = 32)
        @Pattern(regexp = Usernames.PATTERN)
        String username,

        @Schema(
                types = {"string", "null"},
                maxLength = 100,
                description = "2 to 100 characters in any language and direction. Show it in its own "
                        + "bidirectional isolate. Use @username when nothing is visible. Empty removes it (ORG-18).")
        @Nullable
        @CodePointRange(min = 2, max = 100)
        @Pattern(regexp = Text.SINGLE_LINE_PATTERN)
        String nickname) {
    UpdateOwnNamesRequest {
        username = Usernames.normalize(username);
        nickname = Text.singleLine(nickname);
    }

    NameChanges changes() {
        return new NameChanges(username, nickname);
    }

    @Override
    public String toString() {
        return "UpdateOwnNamesRequest[redacted]";
    }
}
