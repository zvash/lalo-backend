package comms.search.internal.query;

import comms.chat.ConversationAccess;
import comms.shared.ConversationId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public record MessageQuery(
        WorkspaceId workspace,
        List<ConversationId> conversations, // TRD 8.9 step 5: always sent as a terms filter with workspace_id
        @Nullable String text, // simple_query_string input; null for a filter-only search
        @Nullable UserId sender,
        @Nullable Instant notBefore, // created_at >= notBefore  (after:)
        @Nullable Instant before, // created_at <  before     (before:)
        MessageSort sort,
        @Nullable MessageSortKey after, // search_after of the previous page
        int limit,
        UserId caller) { // preference only (Q7)
    public MessageQuery {
        Objects.requireNonNull(caller);
        Objects.requireNonNull(sort);
        Objects.requireNonNull(workspace, "workspace");
        conversations = List.copyOf(conversations);
        if (conversations.isEmpty() || conversations.size() > ConversationAccess.MAX_IDS)
            throw new IllegalArgumentException("A message query needs 1 to 10,000 conversations");
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("Invalid limit");
        if (after != null && (after.score() == null) != (sort == MessageSort.DATE))
            throw new IllegalArgumentException("The position does not fit the sort");
    }

    @Override
    public String toString() { // never the text (NFR-11)
        return "MessageQuery[workspace=" + workspace.value() + ", conversations=" + conversations.size() + ", sort="
                + sort + "]";
    }
}
