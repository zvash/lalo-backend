package com.lalo.chat.internal.store;

import com.lalo.shared.ConversationId;
import com.lalo.shared.OrgId;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ConversationLock {
    private final OrgScope scope;
    private final JdbcClient jdbc;

    private final LockTimings timings;

    ConversationLock(LockTimings timings, OrgScope scope, JdbcClient jdbc) {
        this.timings = timings;
        this.scope = scope;
        this.jdbc = jdbc;
    }
    /** ADR-006: every write to a conversation takes this lock first. Empty for missing, closed, foreign or hidden rows. */
    public Optional<LockedConversation> lock(OrgId org, ConversationId id) {
        scope.require(org);
        return timings.measure("conversation", () -> jdbc.sql("""
            select id, kind, last_seq, member_count from chat.conversation
            where id = :id and org_id = :org and status = 'ACTIVE'
            for update
            """)
                .param("id", id.value())
                .param("org", org.value())
                .query(LockedConversation.class)
                .optional());
    }
}
