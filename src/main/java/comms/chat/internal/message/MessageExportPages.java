package comms.chat.internal.message;

import comms.chat.ExportedMessage;
import comms.chat.MessageExport.DayCount;
import comms.chat.internal.store.MessageExportRepository;
import comms.chat.internal.store.WorkspaceScope;
import comms.shared.ConversationId;
import comms.shared.WorkspaceId;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** One scoped read per call. A listener's transaction is joined. A stream opens one transaction per page. */
@Component
@Transactional(readOnly = true)
class MessageExportPages {
    private final WorkspaceScope scope;
    private final MessageExportRepository messages;

    MessageExportPages(WorkspaceScope scope, MessageExportRepository messages) {
        this.scope = scope;
        this.messages = messages;
    }

    Optional<ExportedMessage> find(WorkspaceId workspace, ConversationId conversation, UUID message) {
        scope.enter(workspace);
        return messages.find(workspace, conversation, message);
    }

    List<ExportedMessage> page(
            WorkspaceId workspace,
            @Nullable Instant from,
            @Nullable Instant to,
            @Nullable ExportedMessage after,
            int limit) {
        scope.enter(workspace);
        return messages.page(workspace, from, to, after, limit);
    }

    List<ExportedMessage> deleted(WorkspaceId workspace, List<ExportedMessage> batch) {
        scope.enter(workspace);
        return messages.deleted(workspace, batch);
    }

    Map<LocalDate, DayCount> countByDay(WorkspaceId workspace, Instant from, Instant to) {
        scope.enter(workspace);
        return messages.countByDay(workspace, from, to);
    }
}
