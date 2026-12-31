package comms.organizations.internal.web;

import comms.organizations.internal.membership.MemberView;
import comms.shared.NameDocs;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@io.swagger.v3.oas.annotations.media.Schema(
        requiredProperties = {"nickname", "userId", "username"},
        description =
                "Show the nickname, or @username when the nickname is null or has fewer than 2 visible characters. Isolate each name. Never use profile names here.")
record MemberResponse(
        UUID userId,
        String username,

        @io.swagger.v3.oas.annotations.media.Schema(
                types = {"string", "null"},
                description = NameDocs.NICKNAME)
        @org.jspecify.annotations.Nullable
        String nickname,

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
                row.username(),
                row.nickname(),
                details
                        ? new MemberDetailsResponse(
                                row.role(), row.status(), row.joinedAt(), row.endedAt(), row.email())
                        : null);
    }
}
