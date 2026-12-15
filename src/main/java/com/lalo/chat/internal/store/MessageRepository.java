package com.lalo.chat.internal.store;

import com.lalo.chat.internal.message.MessageView;
import com.lalo.shared.*;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class MessageRepository {
    private static final String COLUMNS =
            "id, seq, kind, sender_id, client_msg_id as client_message_id, body, version, created_at, edited_at, deleted_at";
    private final OrgScope scope;
    private final JdbcClient jdbc;

    MessageRepository(OrgScope scope, JdbcClient jdbc) {
        this.scope = scope;
        this.jdbc = jdbc;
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
}
