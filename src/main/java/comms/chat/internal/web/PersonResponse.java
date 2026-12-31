package comms.chat.internal.web;

import comms.chat.internal.conversation.*;
import comms.shared.NameDocs;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@io.swagger.v3.oas.annotations.media.Schema(requiredProperties = {"nickname", "status", "userId", "username"})
record PersonResponse(
        UUID userId,
        @Schema(types = {"string", "null"}) @Nullable String username,

        @Schema(
                types = {"string", "null"},
                description = NameDocs.NICKNAME)
        @Nullable
        String nickname,

        @Schema(description = "Clients must accept new values.")
        Person.Status status) {
    static PersonResponse of(Person p) {
        return new PersonResponse(p.userId().value(), p.username(), p.nickname(), p.status());
    }

    @Override
    public String toString() {
        return "PersonResponse[userId=" + userId + "]";
    }
}
