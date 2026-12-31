package comms.chat.internal.conversation;

import comms.chat.events.ConversationKind;
import comms.chat.internal.store.*;
import comms.shared.*;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class ConversationList {
    private final WorkspaceScope scope;
    private final ConversationRepository conversations;
    private final ConversationPeople people;
    private final CursorCodec cursors;

    ConversationList(
            WorkspaceScope scope,
            ConversationRepository conversations,
            ConversationPeople people,
            CursorCodec cursors) {
        this.scope = scope;
        this.conversations = conversations;
        this.people = people;
        this.cursors = cursors;
    }

    private ConversationPosition position(String cursor, WorkspaceId workspace, @Nullable ConversationKind kind) {
        var p = cursors.decode(cursor, ConversationPosition.class);
        if (!p.workspaceId().equals(workspace.value()) || !p.kind().equals(kind == null ? "ALL" : kind.name()))
            throw ApiException.validation(List.of(
                    new FieldViolation("cursor", "INVALID_FORMAT", "Use a cursor for this organization and filter.")));
        return p;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public CursorPage<ConversationView> page(
            WorkspaceId workspace, UserId caller, @Nullable ConversationKind kind, @Nullable String cursor, int limit) {
        scope.enter(workspace);
        var after = cursor == null ? null : position(cursor, workspace, kind); // 400 on cursor (Q5 b)
        var rows = people.attach(workspace, conversations.page(workspace, caller, kind, after, limit + 1));
        return CursorPage.fromLookahead(rows, limit, v -> ConversationPosition.of(workspace, kind, v), v -> v, cursors);
    }
}
