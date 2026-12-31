package comms.chat.internal.store;

import comms.shared.ConversationId;
import comms.shared.WorkspaceId;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ConversationLock {
    private final WorkspaceScope scope;
    private final JdbcClient jdbc;

    private final LockTimings timings;

    ConversationLock(LockTimings timings, WorkspaceScope scope, JdbcClient jdbc) {
        this.timings = timings;
        this.scope = scope;
        this.jdbc = jdbc;
    }
    /** ADR-006: every write to a conversation takes this lock first. Empty for missing, closed, foreign or hidden rows. */
    public Optional<LockedConversation> lock(WorkspaceId workspace, ConversationId id) {
        scope.require(workspace);
        return timings.measure("conversation", () -> jdbc.sql("""
            select id, kind, last_seq, member_count from chat.conversation
            where id = :id and workspace_id = :workspace and status = 'ACTIVE'
            for update
            """)
                .param("id", id.value())
                .param("workspace", workspace.value())
                .query(LockedConversation.class)
                .optional());
    }
}
