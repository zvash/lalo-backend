package com.lalo.chat.internal.web;

import java.text.BreakIterator;
import java.util.Locale;

/** Q3 b: at most 200 code points, cut only at a grapheme boundary. The input has at most 201 code points (F13). */
final class PreviewText {
    static final int MAX_CODE_POINTS = 200;

    record Cut(String text, boolean truncated) {
        @Override
        public String toString() {
            return "Cut[redacted]";
        }
    }

    static Cut of(String text) {
        if (text.codePointCount(0, text.length()) <= MAX_CODE_POINTS) return new Cut(text, false);
        int limit = text.offsetByCodePoints(0, MAX_CODE_POINTS);
        var graphemes = BreakIterator.getCharacterInstance(Locale.ROOT); // extended grapheme clusters from JDK 20
        graphemes.setText(text);
        int end = graphemes.preceding(limit + 1); // last boundary at or before the limit
        return new Cut(text.substring(0, Math.max(end, 0)), true);
    }
}
