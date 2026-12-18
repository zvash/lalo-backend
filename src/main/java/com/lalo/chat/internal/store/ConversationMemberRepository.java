package com.lalo.chat.internal.store;

import com.lalo.chat.ConversationAccess;
import com.lalo.shared.ConversationId;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ConversationMemberRepository {
    private static final String ACTIVE = """
            select c.id from chat.conversation_member m
            join chat.conversation c on c.id = m.conversation_id and c.org_id = m.org_id
            where m.org_id = :org and m.user_id = :user and m.status = 'ACTIVE' and c.status = 'ACTIVE'
            """;

    private final OrgScope scope;
    private final JdbcClient jdbc;

    ConversationMemberRepository(OrgScope scope, JdbcClient jdbc) {
        this.scope = scope;
        this.jdbc = jdbc;
    }

    public List<ConversationId> activeConversationIds(OrgId org, UserId user) {
        scope.require(org);
        return jdbc.sql(ACTIVE + "order by c.last_message_at desc nulls last, c.id desc limit :max")
                .param("org", org.value())
                .param("user", user.value())
                .param("max", ConversationAccess.MAX_IDS)
                .query((rs, n) -> new ConversationId(rs.getObject(1, UUID.class)))
                .list();
    }

    public boolean isParticipant(OrgId org, UserId user, ConversationId id) {
        scope.require(org);
        return jdbc.sql(ACTIVE + "and c.id = :id")
                .param("org", org.value())
                .param("user", user.value())
                .param("id", id.value())
                .query(UUID.class)
                .optional()
                .isPresent();
    }

    public void insertDirectPair(OrgId org, ConversationId id, UserId caller, UserId other) {
        scope.require(org);
        jdbc.sql("""
                insert into chat.conversation_member (org_id, conversation_id, user_id)
                values (:org, :id, :caller), (:org, :id, :other)
                """)
                .param("org", org.value())
                .param("id", id.value())
                .param("caller", caller.value())
                .param("other", other.value())
                .update();
    }

    public List<UserId> activeIds(OrgId org, ConversationId id) {
        scope.require(org);
        return jdbc.sql("""
                select user_id from chat.conversation_member
                where org_id = :org and conversation_id = :id and status = 'ACTIVE' order by user_id
                """)
                .param("org", org.value())
                .param("id", id.value())
                .query((rs, n) -> new UserId(rs.getObject(1, UUID.class)))
                .list();
    }

    public void markOwnMessageRead(OrgId org, ConversationId id, UserId sender, long seq) {
        scope.require(org);
        int updated = jdbc.sql("""
                update chat.conversation_member set last_read_seq = greatest(last_read_seq, :seq)
                where conversation_id = :id and org_id = :org and user_id = :sender and status = 'ACTIVE'
                """)
                .param("org", org.value())
                .param("id", id.value())
                .param("sender", sender.value())
                .param("seq", seq)
                .update();
        if (updated != 1) throw new IllegalStateException("Missing active sender");
    }

    public java.util.Optional<Long> advanceRead(OrgId org, ConversationId id, UserId caller, long seq) {
        scope.require(org);
        return jdbc.sql("""
-- After locking the conversation and organization, update only an actual advance.
update chat.conversation_member m
   set last_read_seq = least(:seq, c.last_seq)
  from chat.conversation c
 where m.org_id = :org and m.conversation_id = :id and m.user_id = :caller and m.status = 'ACTIVE'
   and c.org_id = m.org_id and c.id = m.conversation_id and c.status = 'ACTIVE'
   and m.last_read_seq < least(:seq, c.last_seq)
returning m.last_read_seq
""")
                .param("org", org.value())
                .param("id", id.value())
                .param("caller", caller.value())
                .param("seq", seq)
                .query(Long.class)
                .optional();
    }

    public void insertGroup(OrgId org, ConversationId id, UserId creator, List<UserId> others, java.time.Instant at) {
        scope.require(org);
        var users = new java.util.ArrayList<>(others);
        users.add(creator);
        jdbc.sql("""
  insert into chat.conversation_member(conversation_id,org_id,user_id,role,last_read_seq,joined_at,joined_seq,added_by)
  select :id,:org,u,case when u=:creator then 'CREATOR' else 'MEMBER' end,
  case when u=:creator then 1 else 0 end,:at,1,:creator
  from unnest(cast(:users as uuid[])) u
  """)
                .param("org", org.value())
                .param("id", id.value())
                .param("creator", creator.value())
                .param("at", java.sql.Timestamp.from(at))
                .param("users", users.stream().map(UserId::value).toArray(UUID[]::new))
                .update();
    }

    public record Member(UUID userId, String role, java.time.Instant joinedAt) {}

    public List<Member> memberPage(
            OrgId org, ConversationId id, @org.jspecify.annotations.Nullable UUID after, int limit) {
        scope.require(org);
        var query = jdbc.sql(
                        "select user_id,role,joined_at from chat.conversation_member where org_id=:org and conversation_id=:id and status='ACTIVE' "
                                + (after == null ? "" : "and user_id>:after ") + "order by user_id limit :limit")
                .param("org", org.value())
                .param("id", id.value())
                .param("limit", limit);
        if (after != null) query.param("after", after);
        return query.query(Member.class).list();
    }
}
