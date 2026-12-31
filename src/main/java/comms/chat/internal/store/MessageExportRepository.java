package comms.chat.internal.store;

import comms.chat.ExportedMessage;
import comms.chat.MessageExport.DayCount;
import comms.shared.ConversationId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Reads for the search index. {@code message_workspace_created_idx} (V17) serves the page and the day counts. */
@Repository
public class MessageExportRepository {
    private static final String SELECT = """
            select id, conversation_id, sender_id, seq, version, body, created_at, edited_at
              from chat.message
             where workspace_id = :workspace and kind = 'USER'
            """;

    private final WorkspaceScope scope;
    private final JdbcClient jdbc;

    MessageExportRepository(WorkspaceScope scope, JdbcClient jdbc) {
        this.scope = scope;
        this.jdbc = jdbc;
    }

    public Optional<ExportedMessage> find(WorkspaceId workspace, ConversationId conversation, UUID message) {
        scope.require(workspace);
        return jdbc.sql(SELECT + " and conversation_id = :conversation and id = :message")
                .param("workspace", workspace.value())
                .param("conversation", conversation.value())
                .param("message", message)
                .query(MessageExportRepository::row)
                .optional();
    }

    public List<ExportedMessage> page(
            WorkspaceId workspace,
            @Nullable Instant from,
            @Nullable Instant to,
            @Nullable ExportedMessage after,
            int limit) {
        scope.require(workspace);
        // Build the predicate from the bounds that exist, so PostgreSQL can use the index range.
        var sql = new StringBuilder(SELECT);
        if (after != null) sql.append(" and (created_at, id) > (:afterTime, :afterId)");
        else if (from != null) sql.append(" and created_at >= :from");
        if (to != null) sql.append(" and created_at < :to");
        var query = jdbc.sql(sql.append(" order by created_at, id limit :limit").toString())
                .param("workspace", workspace.value())
                .param("limit", limit);
        if (after != null)
            query = query.param("afterTime", Timestamp.from(after.createdAt())).param("afterId", after.id());
        else if (from != null) query = query.param("from", Timestamp.from(from));
        if (to != null) query = query.param("to", Timestamp.from(to));
        return query.query(MessageExportRepository::row).list();
    }

    public List<ExportedMessage> deleted(WorkspaceId workspace, List<ExportedMessage> batch) {
        scope.require(workspace);
        var conversations = batch.stream().map(m -> m.conversationId().value()).toList();
        var ids = batch.stream().map(ExportedMessage::id).toList();
        return jdbc.sql(SELECT + """
                 and deleted_at is not null and (conversation_id,id) in
                 (select * from unnest(cast(:conversations as uuid[]),cast(:ids as uuid[])))
                """)
                .param("workspace", workspace.value())
                .param("conversations", conversations.toArray(UUID[]::new))
                .param("ids", ids.toArray(UUID[]::new))
                .query(MessageExportRepository::row)
                .list();
    }

    public Map<LocalDate, DayCount> countByDay(WorkspaceId workspace, Instant from, Instant to) {
        scope.require(workspace);
        var days = new HashMap<LocalDate, DayCount>();
        jdbc.sql("""
                select (created_at at time zone 'UTC')::date, count(*), sum(version)
                  from chat.message
                 where workspace_id = :workspace and kind = 'USER' and deleted_at is null
                   and created_at >= :from and created_at < :to
                 group by 1
                """)
                .param("workspace", workspace.value())
                .param("from", Timestamp.from(from))
                .param("to", Timestamp.from(to))
                .query(rs -> {
                    days.put(rs.getObject(1, LocalDate.class), new DayCount(rs.getLong(2), rs.getLong(3)));
                });
        return Map.copyOf(days);
    }

    private static ExportedMessage row(ResultSet rs, int number) throws SQLException {
        var edited = rs.getTimestamp("edited_at");
        return new ExportedMessage(
                rs.getObject("id", UUID.class),
                new ConversationId(rs.getObject("conversation_id", UUID.class)),
                new UserId(rs.getObject("sender_id", UUID.class)),
                rs.getLong("seq"),
                rs.getInt("version"),
                rs.getString("body"),
                rs.getTimestamp("created_at").toInstant(),
                edited == null ? null : edited.toInstant());
    }
}
