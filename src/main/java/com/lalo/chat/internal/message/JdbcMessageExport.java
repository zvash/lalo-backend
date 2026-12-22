package com.lalo.chat.internal.message;

import com.lalo.chat.ExportedMessage;
import com.lalo.chat.MessageExport;
import com.lalo.shared.ConversationId;
import com.lalo.shared.OrgId;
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
    public Optional<ExportedMessage> find(OrgId org, ConversationId conversation, UUID message) {
        return pages.find(org, conversation, message);
    }

    @Override
    public Stream<ExportedMessage> stream(OrgId org, @Nullable Instant from, @Nullable Instant to) {
        return Stream.of(org).flatMap(id -> Stream.iterate(
                        pages.page(id, from, to, null, PAGE),
                        page -> !page.isEmpty(),
                        page -> page.size() < PAGE
                                ? List.<ExportedMessage>of()
                                : pages.page(id, from, to, page.getLast(), PAGE))
                .flatMap(List::stream));
    }

    @Override
    public List<ExportedMessage> deleted(OrgId org, List<ExportedMessage> batch) {
        if (batch.size() > 1_000) throw new IllegalArgumentException("The message batch is too large");
        return batch.isEmpty() ? List.of() : pages.deleted(org, batch);
    }

    @Override
    public Map<LocalDate, DayCount> countByDay(OrgId org, Instant from, Instant to) {
        return pages.countByDay(org, from, to);
    }
}
