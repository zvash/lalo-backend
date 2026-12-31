package fixture.chat;

import comms.shared.ConversationId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import fixture.db.OwnerJdbc;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Seed conversations as the owner so the test setup is independent of the application scope. */
public class ChatRows {
    private final JdbcClient jdbc;

    public ChatRows(PostgreSQLContainer db) {
        jdbc = new OwnerJdbc(db).client();
    }

    public ConversationId direct(WorkspaceId org, UserId user, Integer seconds) {
        return direct(org, user, seconds, UUID.randomUUID());
    }

    public ConversationId direct(WorkspaceId org, UserId user, Integer seconds, UUID peer) {
        var id = UUID.randomUUID();
        jdbc.sql("""
            insert into chat.conversation(id,workspace_id,kind,created_by,member_count,user_low,user_high,last_message_at)
            values (:id,:org,'DIRECT',:user,2,least(:user,:peer),greatest(:user,:peer),
                    timestamptz '2026-01-01 UTC' + :seconds * interval '1 second')
            """)
                .param("org", org.value())
                .param("id", id)
                .param("user", user.value())
                .param("peer", peer)
                .param("seconds", seconds)
                .update();
        jdbc.sql("""
            insert into chat.conversation_member(conversation_id,workspace_id,user_id)
            values (?,?,?),(?,?,?)
            """)
                .params(id, org.value(), user.value(), id, org.value(), peer)
                .update();
        return new ConversationId(id);
    }

    public ConversationId group(WorkspaceId org, UserId user, boolean closed, boolean ended) {
        var id = UUID.randomUUID();
        jdbc.sql("""
            insert into chat.conversation(id,workspace_id,kind,created_by,name,member_count,status,closed_at)
            values (?,?,'GROUP',?,'Test',?,?,case when ? then now() end)
            """)
                .params(id, org.value(), user.value(), closed ? 0 : 1, closed ? "CLOSED" : "ACTIVE", closed)
                .update();
        jdbc.sql("""
            insert into chat.conversation_member(conversation_id,workspace_id,user_id,status,ended_at,end_reason)
            values (?,?,?,?,case when ? then now() end,case when ? then 'LEFT_WORKSPACE' end)
            """)
                .params(id, org.value(), user.value(), ended ? "ENDED" : "ACTIVE", ended, ended)
                .update();
        return new ConversationId(id);
    }

    public void bulkGroups(WorkspaceId org, UserId user, int count) {
        jdbc.sql("""
            with groups as (
              insert into chat.conversation(id,workspace_id,kind,created_by,name,member_count,last_message_at)
              select uuidv7(),?,'GROUP',?,'Test',1,timestamptz '2026-01-01 UTC' + n * interval '1 second'
              from generate_series(1,?) n returning id,workspace_id,created_by
            )
            insert into chat.conversation_member(conversation_id,workspace_id,user_id)
            select id,workspace_id,created_by from groups
            """).params(org.value(), user.value(), count).update();
    }

    public void messages(WorkspaceId org, ConversationId id, UserId sender, int count) {
        jdbc.sql("""
            with conversation as (
                update chat.conversation
                set last_seq = :count, last_message_at = now()
                where workspace_id = :org and id = :id
                returning id, workspace_id, last_message_at
            )
            insert into chat.message (conversation_id, workspace_id, seq, id, kind, sender_id, client_msg_id, body, created_at)
            select c.id, c.workspace_id, n, uuidv7(), 'USER', :sender, uuidv7(), 'Test message', c.last_message_at
            from conversation c cross join generate_series(1, :count) n
            """)
                .param("org", org.value())
                .param("id", id.value())
                .param("sender", sender.value())
                .param("count", count)
                .update();
    }

    public void clear(WorkspaceId org) {
        jdbc.sql("delete from chat.conversation_member where workspace_id=?")
                .param(org.value())
                .update();
        jdbc.sql("delete from chat.conversation where workspace_id=?")
                .param(org.value())
                .update();
    }

    public void lastMessageAt(ConversationId id, java.time.Instant at) {
        jdbc.sql("update chat.conversation set last_message_at=? where id=?")
                .params(java.sql.Timestamp.from(at), id.value())
                .update();
    }

    public void readTo(ConversationId id, UserId user, long seq) {
        jdbc.sql("update chat.conversation_member set last_read_seq=? where conversation_id=? and user_id=?")
                .params(seq, id.value(), user.value())
                .update();
    }

    public void systemMessage(WorkspaceId org, ConversationId id, long seq, String json) {
        jdbc.sql("""
 with c as (update chat.conversation set last_seq=?,last_message_at=now() where workspace_id=? and id=? returning *)
 insert into chat.message(conversation_id,workspace_id,seq,id,kind,system_event,created_at)
 select id,workspace_id,last_seq,uuidv7(),'SYSTEM',cast(? as jsonb),last_message_at from c
 """).params(seq, org.value(), id.value(), json).update();
    }

    public void endGroupRow(WorkspaceId org, ConversationId id, UserId user, String reason) {
        jdbc.sql(
                        "update chat.conversation_member set status='ENDED',ended_at=now(),end_reason=? where workspace_id=? and conversation_id=? and user_id=?")
                .params(reason, org.value(), id.value(), user.value())
                .update();
    }
}
