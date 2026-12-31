package comms.chat.internal.message;

import comms.chat.ExportedMessage;
import comms.chat.MessageExport;
import comms.shared.ConversationId;
import comms.shared.WorkspaceId;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
class JdbcMessageExport implements MessageExport {
    static final int PAGE = 500;

    private final MessageExportPages pages;

    JdbcMessageExport(MessageExportPages pages) {
        this.pages = pages;
    }

    @Override
    public Optional<ExportedMessage> find(WorkspaceId workspace, ConversationId conversation, UUID message) {
        return pages.find(workspace, conversation, message);
    }

    @Override
    public Stream<ExportedMessage> stream(WorkspaceId workspace, @Nullable Instant from, @Nullable Instant to) {
        return Stream.of(workspace).flatMap(id -> Stream.iterate(
                        pages.page(id, from, to, null, PAGE),
                        page -> !page.isEmpty(),
                        page -> page.size() < PAGE
                                ? List.<ExportedMessage>of()
                                : pages.page(id, from, to, page.getLast(), PAGE))
                .flatMap(List::stream));
    }

    @Override
    public List<ExportedMessage> deleted(WorkspaceId workspace, List<ExportedMessage> batch) {
        if (batch.size() > 1_000) throw new IllegalArgumentException("The message batch is too large");
        return batch.isEmpty() ? List.of() : pages.deleted(workspace, batch);
    }

    @Override
    public Map<LocalDate, DayCount> countByDay(WorkspaceId workspace, Instant from, Instant to) {
        return pages.countByDay(workspace, from, to);
    }
}
