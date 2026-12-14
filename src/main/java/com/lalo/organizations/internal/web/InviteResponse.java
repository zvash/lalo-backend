package com.lalo.organizations.internal.web;

import com.lalo.organizations.internal.invitation.*;
import java.time.Instant;
import java.util.*;
import org.jspecify.annotations.Nullable;

record InviteResponse(InvitationRole role, List<Item> items) {
    record Item(
            String email,
            InviteItem.Result result,
            @Nullable UUID invitationId,
            @Nullable Instant expiresAt) {
        static Item of(InviteItem i) {
            return new Item(i.email(), i.result(), i.invitationId(), i.expiresAt());
        }

        @Override
        public String toString() {
            return "Item[redacted]";
        }
    }
}
