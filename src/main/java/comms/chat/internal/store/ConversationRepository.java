package comms.chat.internal.store;

import comms.chat.events.ConversationKind;
import comms.chat.internal.conversation.*;
import comms.shared.*;
import java.util.*;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.SimplePropertyRowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ConversationRepository {
    private static final String VISIBLE = """
            select c.id, c.kind, c.created_at, c.name,c.member_count,
                   (select cr.user_id from chat.conversation_member cr where cr.workspace_id=c.workspace_id and cr.conversation_id=c.id and cr.role='CREATOR' and cr.status='ACTIVE') as creator_id,
                   lm.system_event::text as last_system_event, c.last_seq, c.last_message_at, m.last_read_seq,
                   case when c.kind = 'DIRECT'
                        then case when c.user_low = :caller then c.user_high else c.user_low end end as other_user_id,
                   lm.id as last_id, lm.seq as last_message_seq, lm.kind as last_kind, lm.sender_id as last_sender_id,
                   lm.version as last_version,
                   left(lm.body, 201) as last_text,
                   lm.created_at as last_created_at, lm.edited_at as last_edited_at, lm.deleted_at as last_deleted_at
            from chat.conversation c
            join chat.conversation_member m on m.conversation_id = c.id and m.workspace_id = c.workspace_id
            left join chat.message lm on lm.workspace_id = c.workspace_id and lm.conversation_id = c.id and lm.seq = c.last_seq
            where c.workspace_id = :workspace and c.status = 'ACTIVE' and m.user_id = :caller and m.status = 'ACTIVE' and (c.kind='DIRECT' or m.joined_at >= :since)
            """;
    private static final SimplePropertyRowMapper<LastMessage> LAST = new SimplePropertyRowMapper<>(LastMessage.class);
    private static final RowMapper<ConversationView> SUMMARY = (rs, n) -> new ConversationView(
            rs.getObject("id", UUID.class),
            ConversationKind.valueOf(rs.getString("kind")),
            rs.getTimestamp("created_at").toInstant(),
            rs.getLong("last_seq"),
            rs.getTimestamp("last_message_at") == null
                    ? null
                    : rs.getTimestamp("last_message_at").toInstant(),
            rs.getLong("last_read_seq"),
            rs.getObject("other_user_id", UUID.class),
            rs.getObject("last_id") == null ? null : LAST.mapRow(rs, n),
            rs.getString("name"),
            rs.getObject("creator_id", UUID.class),
            rs.getInt("member_count"),
            null);
    private final CurrentRows current;
    private final WorkspaceScope scope;
    private final JdbcClient jdbc;

    ConversationRepository(WorkspaceScope scope, JdbcClient jdbc, CurrentRows current) {
        this.current = current;
        this.scope = scope;
        this.jdbc = jdbc;
    }

    public Optional<ConversationView> view(WorkspaceId workspace, ConversationId id, UserId caller) {
        scope.require(workspace);
        return jdbc.sql(VISIBLE + "and c.id = :id")
                .param("workspace", workspace.value())
                .param("caller", caller.value())
                .param("since", current.since(workspace, caller))
                .param("id", id.value())
                .query(SUMMARY)
                .optional();
    }

    public Optional<ConversationView> findDirect(WorkspaceId workspace, UserId caller, UserId other) {
        scope.require(workspace);
        return jdbc.sql(VISIBLE + """
                and c.kind = 'DIRECT' and c.user_low = least(:caller, :other)
                and c.user_high = greatest(:caller, :other)
                """)
                .param("workspace", workspace.value())
                .param("caller", caller.value())
                .param("since", current.since(workspace, caller))
                .param("other", other.value())
                .query(SUMMARY)
                .optional();
    }

    public boolean insertDirect(WorkspaceId workspace, ConversationId id, UserId caller, UserId other) {
        scope.require(workspace);
        return jdbc.sql("""
                insert into chat.conversation (id, workspace_id, kind, created_by, member_count, user_low, user_high, created_at, updated_at)
                values (:id, :workspace, 'DIRECT', :caller, 2, least(:caller, :other), greatest(:caller, :other),
                        clock_timestamp(), clock_timestamp())
                on conflict (workspace_id, user_low, user_high) where kind = 'DIRECT' do nothing
                returning id
                """)
                .param("workspace", workspace.value())
                .param("id", id.value())
                .param("caller", caller.value())
                .param("other", other.value())
                .query(UUID.class)
                .optional()
                .isPresent();
    }

    public record AllocatedSeq(long seq, java.time.Instant createdAt) {}

    public AllocatedSeq allocate(WorkspaceId workspace, ConversationId id) {
        scope.require(workspace);
        return jdbc.sql("""
                update chat.conversation
                set last_seq = last_seq + 1,
                    last_message_at = greatest(clock_timestamp(), coalesce(last_message_at, created_at))
                where id = :id and workspace_id = :workspace and status = 'ACTIVE'
                returning last_seq as seq, last_message_at as created_at
                """)
                .param("workspace", workspace.value())
                .param("id", id.value())
                .query(AllocatedSeq.class)
                .single();
    }

    public List<ConversationView> page(
            WorkspaceId workspace,
            UserId caller,
            @Nullable ConversationKind kind,
            @Nullable ConversationPosition after,
            int limit) {
        scope.require(workspace);
        String filter = kind == null ? "" : " and c.kind=:kind";
        if (after != null)
            filter += after.hasMessages()
                    ? " and (c.last_message_at < :at or (c.last_message_at = :at and c.id < :id) or c.last_message_at is null)"
                    : " and c.last_message_at is null and c.id < :id";
        var q = jdbc.sql(VISIBLE + filter + " order by c.last_message_at desc nulls last,c.id desc limit :limit")
                .param("workspace", workspace.value())
                .param("caller", caller.value())
                .param("since", current.since(workspace, caller))
                .param("limit", limit);
        if (kind != null) q.param("kind", kind.name());
        if (after != null) {
            q.param("id", after.id());
            if (after.hasMessages()) q.param("at", java.sql.Timestamp.from(after.lastMessageAt()));
        }
        return q.query(SUMMARY).list();
    }

    public java.time.Instant insertGroup(
            WorkspaceId workspace, ConversationId id, UserId creator, String name, int count) {
        scope.require(workspace);
        return jdbc.sql("""
  with t as (select clock_timestamp() as at)
  insert into chat.conversation(id,workspace_id,kind,name,created_by,member_count,last_seq,last_message_at,created_at,updated_at)
  select ?,?,'GROUP',?,?,?,1,t.at,t.at,t.at from t returning created_at
  """)
                .params(id.value(), workspace.value(), name, creator.value(), count)
                .query(java.sql.Timestamp.class)
                .single()
                .toInstant();
    }

    public record Change(long seq, java.time.Instant at, int memberCount, String status, String name) {}

    public Change allocateChange(WorkspaceId workspace, ConversationId id, int delta) {
        return allocateChange(workspace, id, delta, null);
    }

    public Change allocateChange(WorkspaceId workspace, ConversationId id, int delta, @Nullable String name) {
        scope.require(workspace);
        return jdbc.sql("""
with t as (select clock_timestamp() as now)
update chat.conversation c
   set name=coalesce(:name,c.name),last_seq        = c.last_seq + 1,
       last_message_at = greatest(t.now, coalesce(c.last_message_at, c.created_at)),
       updated_at      = greatest(t.now, coalesce(c.last_message_at, c.created_at)),
       member_count    = c.member_count + :delta,
       status          = case when c.member_count + :delta = 0 then 'CLOSED' else c.status end,
       closed_at       = case when c.member_count + :delta = 0
                              then greatest(t.now, coalesce(c.last_message_at, c.created_at)) end
  from t
 where c.workspace_id = :workspace and c.id = :id and c.kind = 'GROUP' and c.status = 'ACTIVE'
returning c.last_seq as seq, c.last_message_at as at, c.member_count, c.status, c.name
""")
                .param("workspace", workspace.value())
                .param("id", id.value())
                .param("delta", delta)
                .param("name", name, java.sql.Types.VARCHAR)
                .query(Change.class)
                .single();
    }
}
