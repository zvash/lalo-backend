package comms.organizations.internal.web;

import comms.organizations.MemberName;
import comms.shared.NameDocs;
import comms.shared.UserId;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@io.swagger.v3.oas.annotations.media.Schema(requiredProperties = {"nickname", "userId", "username"})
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
