package com.lalo.chat.internal.conversation;

import com.lalo.chat.events.ConversationKind;
import com.lalo.chat.internal.store.*;
import com.lalo.shared.*;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class ConversationList {
    private final OrgScope scope;
    private final ConversationRepository conversations;
    private final ConversationPeople people;
    private final CursorCodec cursors;

    ConversationList(
            OrgScope scope, ConversationRepository conversations, ConversationPeople people, CursorCodec cursors) {
        this.scope = scope;
        this.conversations = conversations;
        this.people = people;
        this.cursors = cursors;
    }

    private ConversationPosition position(String cursor, OrgId org, @Nullable ConversationKind kind) {
        var p = cursors.decode(cursor, ConversationPosition.class);
        if (!p.orgId().equals(org.value()) || !p.kind().equals(kind == null ? "ALL" : kind.name()))
            throw ApiException.validation(List.of(
                    new FieldViolation("cursor", "INVALID_FORMAT", "Use a cursor for this organization and filter.")));
        return p;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public CursorPage<ConversationView> page(
            OrgId org, UserId caller, @Nullable ConversationKind kind, @Nullable String cursor, int limit) {
        scope.enter(org);
        var after = cursor == null ? null : position(cursor, org, kind); // 400 on cursor (Q5 b)
        var rows = people.attach(org, conversations.page(org, caller, kind, after, limit + 1));
        return CursorPage.fromLookahead(rows, limit, v -> ConversationPosition.of(org, kind, v), v -> v, cursors);
    }
}
