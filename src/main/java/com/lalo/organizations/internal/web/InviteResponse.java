package com.lalo.organizations.internal.web;

import com.lalo.organizations.internal.invitation.*;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.*;
import org.jspecify.annotations.Nullable;

record InviteResponse(InvitationRole role, List<Item> items) {
    @Schema(name = "InvitationResultItem")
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
