package com.lalo.search.internal.query;

import com.lalo.shared.ApiException;
import com.lalo.shared.FieldViolation;
import com.lalo.shared.Text;
import java.util.List;
import org.jspecify.annotations.Nullable;

public final class SearchText {
    private SearchText() {}

    public static final int MEMBER_MAX = 100, MESSAGE_MAX = 200;

    public static String member(@Nullable String q) {
        var text = normalize(q, MEMBER_MAX);
        if (text == null) throw invalid("NOT_BLANK", "Enter a search term.");
        return text;
    }

    public static @Nullable String message(@Nullable String q) {
        return normalize(q, MESSAGE_MAX);
    }

    private static @Nullable String normalize(@Nullable String q, int max) {
        var text = Text.singleLine(q);
        if (text == null) return null;
        if (!text.matches(Text.SINGLE_LINE_PATTERN)) throw invalid("INVALID_FORMAT", "Use a single line.");
        if (Text.length(text) > max) throw invalid("SIZE", "Use up to " + max + " characters.");
        return text.isBlank() ? null : text;
    }

    private static ApiException invalid(String reason, String message) {
        return ApiException.validation(List.of(new FieldViolation("q", reason, message)));
    }
}
