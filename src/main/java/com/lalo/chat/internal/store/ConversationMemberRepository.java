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

    private final CurrentRows current;
    private final OrgScope scope;
    private final JdbcClient jdbc;

    ConversationMemberRepository(OrgScope scope, JdbcClient jdbc, CurrentRows current) {
        this.current = current;
        this.scope = scope;
        this.jdbc = jdbc;
    }

    public List<ConversationId> activeConversationIds(OrgId org, UserId user) {
        scope.require(org);
        return jdbc.sql(
                        ACTIVE
                                + "and (c.kind='DIRECT' or m.joined_at >= :since) order by c.last_message_at desc nulls last, c.id desc limit :max")
                .param("org", org.value())
                .param("user", user.value())
                .param("since", current.since(org, user))
                .param("max", ConversationAccess.MAX_IDS)
                .query((rs, n) -> new ConversationId(rs.getObject(1, UUID.class)))
                .list();
    }

    public java.util.Optional<ConversationId> directConversationId(OrgId org, UserId user, UserId other) {
        scope.require(org);
        return jdbc.sql(
                        ACTIVE
                                + "and c.kind='DIRECT' and c.user_low=least(:user,:other) and c.user_high=greatest(:user,:other)")
                .param("org", org.value())
                .param("user", user.value())
                .param("other", other.value())
                .query(UUID.class)
                .optional()
                .map(ConversationId::new);
    }

    public boolean isParticipant(OrgId org, UserId user, ConversationId id) {
        scope.require(org);
        return jdbc.sql(ACTIVE + "and (c.kind='DIRECT' or m.joined_at >= :since) and c.id = :id")
                .param("org", org.value())
                .param("user", user.value())
                .param("since", current.since(org, user))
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

    public java.util.Optional<String> role(OrgId org, ConversationId id, UserId caller) {
        scope.require(org);
        return jdbc.sql(
                        "select role from chat.conversation_member where org_id=? and conversation_id=? and user_id=? and status='ACTIVE'")
                .params(org.value(), id.value(), caller.value())
                .query(String.class)
                .optional();
    }

    public record State(
            UUID userId,
            String status,
            @org.jspecify.annotations.Nullable String endReason) {}

    public List<State> rowsFor(OrgId org, ConversationId id, List<UserId> requested) {
        scope.require(org);
        return jdbc.sql("""
 select user_id,status,end_reason from chat.conversation_member
 where org_id=:org and conversation_id=:id and user_id in (:users)
 """)
                .param("org", org.value())
                .param("id", id.value())
                .param("users", requested.stream().map(UserId::value).toList())
                .query(State.class)
                .list();
    }

    public void admit(
            OrgId org, ConversationId id, UserId caller, List<UserId> users, ConversationRepository.Change next) {
        scope.require(org);
        int count = jdbc.sql("""
insert into chat.conversation_member as m (conversation_id, org_id, user_id, role, status, last_read_seq,
                                           joined_at, joined_seq, added_by)
select :id, :org, u, 'MEMBER', 'ACTIVE', :seq - 1, :at, :seq, :caller from unnest(cast(:users as uuid[])) as u
on conflict (conversation_id, user_id) do update
   set role = 'MEMBER', status = 'ACTIVE', last_read_seq = excluded.last_read_seq, joined_at = excluded.joined_at,
       joined_seq = excluded.joined_seq, added_by = excluded.added_by,
       ended_at = null, ended_by = null, end_reason = null
 where m.status = 'ENDED' and m.org_id = excluded.org_id
""")
                .param("org", org.value())
                .param("id", id.value())
                .param("caller", caller.value())
                .param("seq", next.seq())
                .param("at", java.sql.Timestamp.from(next.at()))
                .param("users", users.stream().map(UserId::value).toArray(UUID[]::new))
                .update();
        if (count != users.size()) throw new IllegalStateException("Incomplete group admission");
    }

    public void end(
            OrgId org,
            ConversationId id,
            UserId target,
            @org.jspecify.annotations.Nullable UserId actor,
            com.lalo.chat.events.GroupRemovalReason reason,
            java.time.Instant at) {
        scope.require(org);
        int changed = jdbc.sql("""
 update chat.conversation_member set status='ENDED',ended_at=?,ended_by=?,end_reason=?
 where org_id=? and conversation_id=? and user_id=? and status='ACTIVE'
 """)
                .params(
                        java.sql.Timestamp.from(at),
                        actor == null ? null : actor.value(),
                        reason.name(),
                        org.value(),
                        id.value(),
                        target.value())
                .update();
        if (changed != 1) throw new IllegalStateException("Missing departing member");
    }

    public List<UserId> candidates(OrgId org, ConversationId id) {
        scope.require(org);
        return jdbc.sql("""
 select user_id from chat.conversation_member where org_id=? and conversation_id=? and status='ACTIVE'
 order by joined_seq,user_id
 """)
                .params(org.value(), id.value())
                .query((rs, n) -> new UserId(rs.getObject(1, UUID.class)))
                .list();
    }

    public UserId creator(OrgId org, ConversationId id) {
        scope.require(org);
        return jdbc.sql("""
                select user_id from chat.conversation_member
                where org_id = ? and conversation_id = ? and status = 'ACTIVE' and role = 'CREATOR'
                """)
                .params(org.value(), id.value())
                .query((rs, n) -> new UserId(rs.getObject(1, UUID.class)))
                .single();
    }

    public void promote(OrgId org, ConversationId id, UserId next) {
        scope.require(org);
        if (jdbc.sql("""
 update chat.conversation_member set role='CREATOR'
 where org_id=? and conversation_id=? and user_id=? and status='ACTIVE' and role='MEMBER'
 """).params(org.value(), id.value(), next.value()).update() != 1)
            throw new IllegalStateException("Missing successor");
    }

    public List<ConversationId> activeGroupsOf(
            OrgId org, UserId user, @org.jspecify.annotations.Nullable UUID after, int limit) {
        scope.require(org);
        var q = jdbc.sql(ACTIVE + "and c.kind='GROUP' " + (after == null ? "" : "and c.id>:after ")
                        + "order by c.id limit :limit")
                .param("org", org.value())
                .param("user", user.value())
                .param("limit", limit);
        if (after != null) q.param("after", after);
        return q.query((rs, n) -> new ConversationId(rs.getObject(1, UUID.class)))
                .list();
    }

    public java.util.Optional<Member> activeRow(OrgId org, ConversationId id, UserId user) {
        scope.require(org);
        return jdbc.sql(
                        "select user_id,role,joined_at from chat.conversation_member where org_id=? and conversation_id=? and user_id=? and status='ACTIVE'")
                .params(org.value(), id.value(), user.value())
                .query(Member.class)
                .optional();
    }

    public List<UserId> currentIds(OrgId org, ConversationId id) {
        return current.filter(org, memberPage(org, id, null, Integer.MAX_VALUE));
    }

    public List<UserId> currentMembers(OrgId org, List<Member> rows) {
        scope.require(org);
        return current.filter(org, rows);
    }
}
