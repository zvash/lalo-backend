package comms.chat.internal.message;

import comms.chat.ExportedMessage;
import comms.chat.MessageExport.DayCount;
import comms.chat.internal.store.MessageExportRepository;
import comms.chat.internal.store.OrgScope;
import comms.shared.ConversationId;
import comms.shared.OrgId;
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
    private final OrgScope scope;
    private final MessageExportRepository messages;

    MessageExportPages(OrgScope scope, MessageExportRepository messages) {
        this.scope = scope;
        this.messages = messages;
    }

    Optional<ExportedMessage> find(OrgId org, ConversationId conversation, UUID message) {
        scope.enter(org);
        return messages.find(org, conversation, message);
    }

    List<ExportedMessage> page(
            OrgId org, @Nullable Instant from, @Nullable Instant to, @Nullable ExportedMessage after, int limit) {
        scope.enter(org);
        return messages.page(org, from, to, after, limit);
    }

    List<ExportedMessage> deleted(OrgId org, List<ExportedMessage> batch) {
        scope.enter(org);
        return messages.deleted(org, batch);
    }

    Map<LocalDate, DayCount> countByDay(OrgId org, Instant from, Instant to) {
        scope.enter(org);
        return messages.countByDay(org, from, to);
    }
}
