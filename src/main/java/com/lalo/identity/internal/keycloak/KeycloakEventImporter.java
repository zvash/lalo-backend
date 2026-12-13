package com.lalo.identity.internal.keycloak;

import com.lalo.identity.internal.store.*;
import com.lalo.shared.UuidV7;
import java.time.*;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

@Service
class KeycloakEventImporter {
    private static final int PAGE = 100;
    // A full response at this limit is ambiguous. Leave the checkpoint unchanged and alert.
    private static final int TIE_LIMIT = 10001;
    private final KeycloakEventsClient client;
    private final EventCursorRepository cursors;
    private final SecurityAuditLogRepository audit;
    private final IdentityLinkRepository links;
    private final TransactionTemplate transactions;
    private final UuidV7 ids;
    private final String issuer;
    private final ImportMetrics metrics;

    KeycloakEventImporter(
            KeycloakEventsClient client,
            EventCursorRepository cursors,
            SecurityAuditLogRepository audit,
            IdentityLinkRepository links,
            TransactionTemplate transactions,
            UuidV7 ids,
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer,
            ImportMetrics metrics) {
        this.client = client;
        this.cursors = cursors;
        this.audit = audit;
        this.links = links;
        this.transactions = transactions;
        this.ids = ids;
        this.issuer = issuer;
        this.metrics = metrics;
    }

    void scan(EventStream stream, Instant end) {
        var oldest = end.minus(Duration.ofDays(7));
        var checkpoint = cursors.through(stream.source);
        var start = oldest;
        if (checkpoint.isPresent()) {
            var last = checkpoint.get();
            if (last.isBefore(oldest)) {
                metrics.gap(stream);
            } else {
                var overlap = last.minus(Duration.ofMinutes(5));
                if (overlap.isAfter(oldest)) start = overlap;
            }
        }
        while (!start.isAfter(end)) {
            var until = start.plus(Duration.ofDays(1)).minusMillis(1);
            if (until.isAfter(end)) until = end;
            window(stream, start.toEpochMilli(), until.toEpochMilli());
            start = until.plusMillis(1);
        }
    }

    // Keycloak sorts by time only. Never offset into a tie. Re-read the last millisecond on the next page.
    private void window(EventStream stream, long from, long end) {
        while (from <= end) {
            var rows = client.read(stream, from, end, PAGE);
            validate(rows, from, end);
            if (rows.size() < PAGE) {
                save(stream, rows, rows.size(), Instant.ofEpochMilli(end));
                return;
            }
            long boundary = rows.get(rows.size() - 1).get("time").asLong();
            int complete = 0;
            while (complete < rows.size() && rows.get(complete).get("time").asLong() < boundary) complete++;
            if (complete > 0) {
                save(stream, rows, complete, null);
                from = boundary;
            } else {
                var tied = client.read(stream, boundary, boundary, TIE_LIMIT);
                validate(tied, boundary, boundary);
                var seen = new HashSet<String>();
                for (var event : tied) seen.add(event.get("id").asString());
                if (tied.size() < PAGE
                        || tied.size() >= TIE_LIMIT
                        || rows.values().stream()
                                .anyMatch(
                                        event -> !seen.contains(event.get("id").asString())))
                    throw new IllegalStateException("Incomplete event timestamp");
                save(stream, tied, tied.size(), boundary == end ? Instant.ofEpochMilli(end) : null);
                from = boundary + 1;
            }
        }
    }

    private static void validate(JsonNode rows, long from, long end) {
        var ids = new HashSet<String>();
        long previous = from;
        for (var row : rows) {
            var at = row.path("time");
            if (!at.isIntegralNumber()
                    || at.asLong() < previous
                    || at.asLong() > end
                    || !ids.add(row.path("id").asString("")))
                throw new IllegalStateException("Invalid event order or identity");
            previous = at.asLong();
        }
    }

    private void save(EventStream stream, JsonNode rows, int count, @Nullable Instant completed) {
        var events = new ArrayList<KeycloakEvent>();
        for (int i = 0; i < count; i++) KeycloakEvent.parse(stream, rows.get(i)).ifPresent(events::add);
        for (int offset = 0; offset < Math.max(1, events.size()); offset += PAGE) {
            int to = Math.min(events.size(), offset + PAGE);
            var page = events.subList(offset, to);
            transactions.executeWithoutResult(status -> {
                for (var event : page) {
                    var linked = event.subject() == null
                            ? null
                            : links.existingUser(issuer, event.subject()).orElse(null);
                    audit.insertImported(ids.generateId(), event.resolve(linked), event.time(), event.sourceId());
                }
                if (completed != null && to == events.size()) cursors.advance(stream.source, completed);
            });
        }
    }
}
