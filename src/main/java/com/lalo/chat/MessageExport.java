package com.lalo.chat;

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

/** Chat's read API for the search index (TRD 6.4, 11.4). USER messages only: system messages are never exported.
 *  It checks no permission. Search may only use deleted to remove hits after checking access (TRD 8.9). */
public interface MessageExport {

    /** The current state of one message. Empty if it does not exist, was purged or is a system message. */
    Optional<ExportedMessage> find(OrgId orgId, ConversationId conversationId, UUID messageId);

    /** Messages with {@code from <= created_at < to} by creation time, deleted ones included. A null bound is open.
     *  Reads pages of 500 lazily, each in its own short transaction for this organization (TRD 7.4). */
    Stream<ExportedMessage> stream(OrgId orgId, @Nullable Instant from, @Nullable Instant to);

    /** Recheck a batch of up to 1,000 exported messages after an index write or before returning search hits. Return current tombstones only. */
    List<ExportedMessage> deleted(OrgId orgId, List<ExportedMessage> batch);

    /** Live messages per UTC day in the same range. Days without messages are absent. */
    Map<LocalDate, DayCount> countByDay(OrgId orgId, Instant from, Instant to);

    record DayCount(long messages, long versions) {}
}
