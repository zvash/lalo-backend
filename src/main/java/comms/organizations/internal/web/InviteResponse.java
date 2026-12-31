package comms.organizations.internal.web;

import comms.organizations.internal.invitation.*;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.*;
import org.jspecify.annotations.Nullable;

@io.swagger.v3.oas.annotations.media.Schema(requiredProperties = {"items", "role"})
record InviteResponse(InvitationRole role, List<Item> items) {
    @Schema(
            name = "InvitationResultItem",
            requiredProperties = {"email", "expiresAt", "invitationId", "result"})
    record Item(
            String email,
            InviteItem.Result result,
            @Schema(types = {"string", "null"}) @Nullable UUID invitationId,
            @Schema(types = {"string", "null"}) @Nullable Instant expiresAt) {
        static Item of(InviteItem i) {
            return new Item(i.email(), i.result(), i.invitationId(), i.expiresAt());
        }

        @Override
        public String toString() {
            return "Item[redacted]";
        }
    }
}
