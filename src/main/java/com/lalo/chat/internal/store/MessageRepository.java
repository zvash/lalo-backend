package com.lalo.chat.internal.store;

import com.lalo.chat.internal.message.MessageView;
import com.lalo.shared.*;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.SimplePropertyRowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class MessageRepository {
    private static final String COLUMNS =
            "id, seq, kind, sender_id, client_msg_id as client_message_id, body, version, created_at, edited_at, deleted_at, system_event::text as system_event";
    private static final SimplePropertyRowMapper<MessageView> MESSAGE_ROW =
            new SimplePropertyRowMapper<>(MessageView.class);
    private final CurrentRows current;
    private final OrgScope scope;
    private final JdbcClient jdbc;

    MessageRepository(OrgScope scope, JdbcClient jdbc, CurrentRows current) {
        this.current = current;
        this.scope = scope;
        this.jdbc = jdbc;
    }

    public Optional<List<MessageView>> visibleRange(
            OrgId org, ConversationId id, UserId caller, @Nullable Long beforeSeq, @Nullable Long afterSeq, int limit) {
        scope.require(org);
        var order = afterSeq == null ? "desc" : "asc";
        var query = jdbc.sql("""
                select page.*
                from chat.conversation c
                join chat.conversation_member m on m.conversation_id = c.id and m.org_id = c.org_id
                left join lateral (
                    select %s from chat.message
                    where org_id = c.org_id and conversation_id = c.id
                    %s
                    %s
                    order by seq %s limit :limit
                ) page on true
                where c.org_id = :org and c.id = :id and c.status = 'ACTIVE'
                  and m.user_id = :caller and m.status = 'ACTIVE' and (c.kind='DIRECT' or m.joined_at >= :since)
                order by page.seq %s
                """.formatted(
                                COLUMNS,
                                beforeSeq == null ? "" : "and seq < :beforeSeq",
                                afterSeq == null ? "" : "and seq > :afterSeq",
                                order,
                                order))
                .param("org", org.value())
                .param("id", id.value())
                .param("caller", caller.value())
                .param("since", current.since(org, caller))
                .param("limit", limit);
        if (beforeSeq != null) query.param("beforeSeq", beforeSeq);
        if (afterSeq != null) query.param("afterSeq", afterSeq);
        return query.query(rs -> {
            if (!rs.next()) return Optional.empty();
            if (rs.getObject("id") == null) return Optional.of(List.of());
            var rows = new ArrayList<MessageView>();
            do {
                rows.add(MESSAGE_ROW.mapRow(rs, rows.size()));
            } while (rs.next());
            return Optional.of(rows);
        });
    }

    public Optional<MessageView> findSent(OrgId org, ConversationId id, UserId sender, UUID clientMessageId) {
        scope.require(org);
        return jdbc.sql("select " + COLUMNS + """
                 from chat.message
                 where org_id = :org and conversation_id = :id and sender_id = :sender and client_msg_id = :client
                """)
                .param("org", org.value())
                .param("id", id.value())
                .param("sender", sender.value())
                .param("client", clientMessageId)
                .query(MessageView.class)
                .optional();
    }

    public MessageView insertUser(
            OrgId org,
            ConversationId id,
            UUID messageId,
            ConversationRepository.AllocatedSeq next,
            UserId sender,
            UUID clientMessageId,
            String text) {
        scope.require(org);
        return jdbc.sql("""
                insert into chat.message (conversation_id, seq, id, org_id, kind, sender_id, client_msg_id, body, version, created_at)
                values (:id, :seq, :messageId, :org, 'USER', :sender, :client, :body, 1, :created)
                returning
                """ + COLUMNS)
                .param("org", org.value())
                .param("id", id.value())
                .param("seq", next.seq())
                .param("messageId", messageId)
                .param("sender", sender.value())
                .param("client", clientMessageId)
                .param("body", text)
                .param("created", java.sql.Timestamp.from(next.createdAt()))
                .query(MessageView.class)
                .single();
    }

    public Optional<MessageView> find(OrgId org, ConversationId id, UUID messageId) {
        scope.require(org);
        return jdbc.sql("select " + COLUMNS
                        + " from chat.message where org_id=:org and conversation_id=:id and id=:messageId")
                .param("org", org.value())
                .param("id", id.value())
                .param("messageId", messageId)
                .query(MESSAGE_ROW)
                .optional();
    }

    public MessageView edit(OrgId org, ConversationId id, UUID messageId, UserId caller, String text) {
        scope.require(org);
        return jdbc.sql("""
update chat.message
   set body = :body, version = version + 1,
       edited_at = greatest(clock_timestamp(), created_at, coalesce(edited_at, created_at))
 where org_id = :org and conversation_id = :id and id = :messageId
   and kind = 'USER' and sender_id = :caller and deleted_at is null
returning
""" + COLUMNS)
                .param("org", org.value())
                .param("id", id.value())
                .param("messageId", messageId)
                .param("caller", caller.value())
                .param("body", text)
                .query(MESSAGE_ROW)
                .single();
    }

    public MessageView delete(OrgId org, ConversationId id, UUID messageId, UserId caller) {
        scope.require(org);
        return jdbc.sql("""
-- Q8 b, d. The text goes in the same statement that marks the deletion (V14 check, F8).
update chat.message
   set body = null, version = version + 1,
       deleted_at = greatest(clock_timestamp(), created_at, coalesce(edited_at, created_at))
 where org_id = :org and conversation_id = :id and id = :messageId
   and kind = 'USER' and sender_id = :caller and deleted_at is null
returning
""" + COLUMNS)
                .param("org", org.value())
                .param("id", id.value())
                .param("messageId", messageId)
                .param("caller", caller.value())
                .query(MESSAGE_ROW)
                .single();
    }

    public com.lalo.chat.events.SystemMessage insertSystem(
            OrgId org,
            ConversationId id,
            UUID messageId,
            long seq,
            java.time.Instant at,
            com.lalo.chat.internal.group.SystemEvent event) {
        scope.require(org);
        jdbc.sql("""
 insert into chat.message(conversation_id,seq,id,org_id,kind,system_event,version,created_at)
 values(?,?,?,?,'SYSTEM',cast(? as jsonb),1,?)
 """)
                .params(
                        id.value(),
                        seq,
                        messageId,
                        org.value(),
                        com.lalo.chat.internal.group.SystemEvents.write(event),
                        java.sql.Timestamp.from(at))
                .update();
        return new com.lalo.chat.events.SystemMessage(
                messageId, seq, event.type(), event.actorId(), event.userIds(), event.name(), at);
    }
}
