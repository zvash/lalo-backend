package com.lalo.search.internal.web;

import com.lalo.search.internal.query.MessageCriteria;
import com.lalo.search.internal.query.MessageSort;
import com.lalo.search.internal.query.QueryParser;
import com.lalo.search.internal.query.SearchText;
import com.lalo.shared.ApiException;
import com.lalo.shared.ConversationId;
import com.lalo.shared.FieldViolation;
import com.lalo.shared.UserId;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Query parameters of message search (TRD 9.2). Validated by hand to report the documented fields. */
record MessageSearchParams(
        @Parameter(description = """
                Words and "exact phrases". Filter words: from:@username, before:YYYY-MM-DD and after:YYYY-MM-DD \
                (UTC days; after includes the day, before excludes it). Up to 200 characters. May be empty when \
                another filter is set.""") @Nullable String q,

        @Parameter(description = "Sender user ID.", schema = @Schema(type = "string", format = "uuid")) @Nullable
        String from,

        @Parameter(description = "Only the DM with this user ID.", schema = @Schema(type = "string", format = "uuid"))
        @Nullable
        String with,

        @Parameter(description = "Only this DM or group.", schema = @Schema(type = "string", format = "uuid")) @Nullable
        String conversationId,

        @Parameter(
                description = "Messages created before this time.",
                schema = @Schema(type = "string", format = "date-time"))
        @Nullable
        String before,

        @Parameter(
                description = "Messages created at or after this time.",
                schema = @Schema(type = "string", format = "date-time"))
        @Nullable
        String after,

        @Parameter(
                schema =
                        @Schema(
                                allowableValues = {"relevance", "date"},
                                defaultValue = "relevance"))
        @Nullable
        String sort) {

    /** 400 VALIDATION_FAILED with INVALID_FORMAT, SIZE or NOT_BLANK on the field, sorted by field. */
    MessageCriteria criteria() {
        var errors = new ArrayList<FieldViolation>();
        var sender = uuid("from", from, errors);
        var peer = uuid("with", with, errors);
        var conversation = uuid("conversationId", conversationId, errors);
        var start = time("after", after, errors);
        var end = time("before", before, errors);
        if (sort != null && !Set.of("date", "relevance").contains(sort)) errors.add(invalid("sort"));
        String text = null;
        try {
            text = SearchText.message(q);
        } catch (ApiException e) {
            for (Object item : (List<?>) e.properties().get("errors")) errors.add((FieldViolation) item);
        }
        if (text == null
                && errors.stream().noneMatch(e -> e.field().equals("q"))
                && from == null
                && with == null
                && before == null
                && after == null
                && conversationId == null)
            errors.add(new FieldViolation("q", "NOT_BLANK", "Enter text or choose a filter."));
        if (!errors.isEmpty()) throw ApiException.validation(errors);
        return MessageCriteria.of(
                QueryParser.parse(text),
                sender == null ? null : new UserId(sender),
                peer == null ? null : new UserId(peer),
                conversation == null ? null : new ConversationId(conversation),
                start,
                end,
                "date".equals(sort) ? MessageSort.DATE : MessageSort.RELEVANCE);
    }

    private static FieldViolation invalid(String field) {
        return new FieldViolation(field, "INVALID_FORMAT", "Use the correct format.");
    }

    private static @Nullable UUID uuid(String field, @Nullable String value, List<FieldViolation> errors) {
        if (value == null) return null;
        try {
            var id = UUID.fromString(value);
            if (id.toString().equalsIgnoreCase(value)) return id;
        } catch (IllegalArgumentException ignored) {
        }
        errors.add(invalid(field));
        return null;
    }

    private static @Nullable Instant time(String field, @Nullable String value, List<FieldViolation> errors) {
        if (value == null) return null;
        try {
            if (value.matches(
                    "[0-9]{4}-[0-9]{2}-[0-9]{2}[Tt][0-9]{2}:[0-9]{2}:[0-9]{2}(\\.[0-9]{1,9})?([Zz]|[+-][0-9]{2}:[0-9]{2})"))
                return java.time.OffsetDateTime.parse(value).toInstant();
        } catch (java.time.DateTimeException ignored) {
        }
        errors.add(invalid(field));
        return null;
    }

    @Override
    public String toString() {
        return "MessageSearchParams[redacted]";
    }
}
