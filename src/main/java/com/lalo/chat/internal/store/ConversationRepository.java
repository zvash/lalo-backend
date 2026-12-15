package com.lalo.chat.internal.store;

import com.lalo.chat.internal.conversation.ConversationView;
import com.lalo.shared.*;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ConversationRepository {
    private static final String VISIBLE = """
            select c.id, c.kind, c.created_at, c.last_seq, c.last_message_at, m.last_read_seq,
                   case when c.user_low = :caller then c.user_high else c.user_low end as other_user_id
            from chat.conversation c
            join chat.conversation_member m on m.conversation_id = c.id and m.org_id = c.org_id
            where c.org_id = :org and c.status = 'ACTIVE' and m.user_id = :caller and m.status = 'ACTIVE'
            """;
    private final OrgScope scope;
    private final JdbcClient jdbc;

    ConversationRepository(OrgScope scope, JdbcClient jdbc) {
        this.scope = scope;
        this.jdbc = jdbc;
    }

    public Optional<ConversationView> view(OrgId org, ConversationId id, UserId caller) {
        scope.require(org);
        return jdbc.sql(VISIBLE + "and c.id = :id")
                .param("org", org.value())
                .param("caller", caller.value())
                .param("id", id.value())
                .query(ConversationView.class)
                .optional();
    }

    public Optional<ConversationView> findDirect(OrgId org, UserId caller, UserId other) {
        scope.require(org);
        return jdbc.sql(VISIBLE + """
                and c.kind = 'DIRECT' and c.user_low = least(:caller, :other)
                and c.user_high = greatest(:caller, :other)
                """)
                .param("org", org.value())
                .param("caller", caller.value())
                .param("other", other.value())
                .query(ConversationView.class)
                .optional();
    }

    public boolean insertDirect(OrgId org, ConversationId id, UserId caller, UserId other) {
        scope.require(org);
        return jdbc.sql("""
                insert into chat.conversation (id, org_id, kind, created_by, member_count, user_low, user_high, created_at, updated_at)
                values (:id, :org, 'DIRECT', :caller, 2, least(:caller, :other), greatest(:caller, :other),
                        clock_timestamp(), clock_timestamp())
                on conflict (org_id, user_low, user_high) where kind = 'DIRECT' do nothing
                returning id
                """)
                .param("org", org.value())
                .param("id", id.value())
                .param("caller", caller.value())
                .param("other", other.value())
                .query(UUID.class)
                .optional()
                .isPresent();
    }

    public record AllocatedSeq(long seq, java.time.Instant createdAt) {}

    public AllocatedSeq allocate(OrgId org, ConversationId id) {
        scope.require(org);
        return jdbc.sql("""
                update chat.conversation
                set last_seq = last_seq + 1,
                    last_message_at = greatest(clock_timestamp(), coalesce(last_message_at, created_at))
                where id = :id and org_id = :org and status = 'ACTIVE'
                returning last_seq as seq, last_message_at as created_at
                """)
                .param("org", org.value())
                .param("id", id.value())
                .query(AllocatedSeq.class)
                .single();
    }
}
