package com.lalo.search.internal.opensearch;

import com.lalo.search.internal.query.TextPart;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

final class Highlights {
    static @Nullable String best(Map<String, List<String>> fields, String... keys) {
        String fallback = null;
        for (var key : keys)
            for (var part : fields.getOrDefault(key, List.of())) {
                if (part.contains(OpenSearchQueries.START)) return part;
                if (fallback == null) fallback = part;
            }
        return fallback;
    }

    private static void add(List<TextPart> parts, StringBuilder text, boolean match) {
        if (text.isEmpty()) return;
        if (!parts.isEmpty() && parts.getLast().match() == match)
            text.insert(0, parts.removeLast().text());
        parts.add(new TextPart(text.toString(), match));
        text.setLength(0);
    }
    /** Turns a fragment with START and END marks into parts. The text is returned as stored; nothing is HTML (Q2). */
    static List<TextPart> parts(@Nullable String fragment) {
        if (fragment == null) return List.of();
        // Protect control marks from trimming at fragment boundaries. Keep user word joiners intact.
        fragment = fragment.replace("\u2060\u0002", "\u0002").replace("\u0003\u2060", "\u0003");
        var parts = new ArrayList<TextPart>();
        var text = new StringBuilder();
        boolean match = false;
        for (int at = 0; at < fragment.length(); at++) {
            char c = fragment.charAt(at);
            if (c == '\u0002' || c == '\u0003') {
                add(parts, text, match); // merges with the previous part when both have the same match flag
                match = c == '\u0002';
            } else text.append(c);
        }
        add(parts, text, match);
        return List.copyOf(parts);
    }
}
