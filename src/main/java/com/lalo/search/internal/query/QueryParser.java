package com.lalo.search.internal.query;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.StringJoiner;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/** SRC-09. Outside quotes: from:@name (or from:name), before:YYYY-MM-DD, after:YYYY-MM-DD, keys in any case.
 *  A word with an invalid value stays text. Everything else goes to simple_query_string unchanged (TRD 11.3). */
public final class QueryParser {
    private static final Pattern FILTER = Pattern.compile("(?i)(from|before|after):(\\S+)");
    private static final Pattern USERNAME = Pattern.compile("[a-z0-9]+([._-][a-z0-9]+)*");

    public static ParsedQuery parse(@Nullable String q) {
        var text = new StringJoiner(" ");
        var usernames = new LinkedHashSet<String>();
        Instant notBefore = null, before = null;
        for (var token : tokens(q)) { // whitespace outside quotes; a quoted run, closed or not, is one token
            var filter = token.startsWith("\"") ? null : FILTER.matcher(token);
            if (filter != null && filter.matches()) {
                var value = filter.group(2);
                switch (filter.group(1).toLowerCase(Locale.ROOT)) {
                    case "from" -> {
                        var name = (value.startsWith("@") ? value.substring(1) : value).toLowerCase(Locale.ROOT);
                        if (name.length() >= 3
                                && name.length() <= 32
                                && USERNAME.matcher(name).matches()) {
                            usernames.add(name);
                            continue;
                        }
                    }
                    case "after" -> {
                        var day = day(value);
                        if (day != null) {
                            notBefore = later(notBefore, day);
                            continue;
                        }
                    }
                    case "before" -> {
                        var day = day(value);
                        if (day != null) {
                            before = earlier(before, day);
                            continue;
                        }
                    }
                    default -> {}
                }
            }
            text.add(token);
        }
        return new ParsedQuery(text.length() == 0 ? null : text.toString(), Set.copyOf(usernames), notBefore, before);
    }

    /** UTC midnight of an ISO date (Q5). */
    private static @Nullable Instant day(String value) {
        if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) return null;
        try {
            return java.time.LocalDate.parse(value)
                    .atStartOfDay(java.time.ZoneOffset.UTC)
                    .toInstant();
        } catch (java.time.DateTimeException invalid) {
            return null;
        }
    }

    static @Nullable Instant later(@Nullable Instant a, @Nullable Instant b) {
        return a == null || b != null && b.isAfter(a) ? b : a;
    }

    static @Nullable Instant earlier(@Nullable Instant a, @Nullable Instant b) {
        return a == null || b != null && b.isBefore(a) ? b : a;
    }

    private static List<String> tokens(@Nullable String input) {
        if (input == null) return List.of();
        var result = new ArrayList<String>();
        int start = 0;
        boolean quoted = false, escaped = false;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (!escaped && c == '"') quoted = !quoted;
            if (!quoted && !escaped && (Character.isWhitespace(c) || Character.isSpaceChar(c))) {
                if (start < i) result.add(input.substring(start, i));
                start = i + 1;
            }
            escaped = !escaped && c == '\\';
        }
        if (start < input.length()) result.add(input.substring(start));
        return result;
    }
}
