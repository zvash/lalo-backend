package com.lalo.shared;

import java.text.Normalizer;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/** Normalize request fields before validation (TRD §12.7). */
public final class Text {
    /** Use with @Pattern on names to reject line and paragraph separators after normalization. */
    public static final String SINGLE_LINE_PATTERN = "[^\\u2028\\u2029]*";

    private static final Pattern CONTROLS = Pattern.compile("\\p{Cc}");
    private static final Pattern MESSAGE_CONTROLS = Pattern.compile("[\\p{Cc}&&[^\\n\\t]]");

    private Text() {}

    /** Preserve message spacing and indentation. Count the entire result against the length limit. */
    public static @Nullable String multiLine(@Nullable String value) {
        if (value == null) {
            return null;
        }
        var lines = value.replace("\r\n", "\n").replace('\r', '\n');
        return normalize(lines, MESSAGE_CONTROLS);
    }

    /** Trim spaces only so even leading or trailing U+2028 and U+2029 reach the field validator. */
    public static @Nullable String singleLine(@Nullable String value) {
        if (value == null) {
            return null;
        }
        var name = normalize(value, CONTROLS);
        int start = 0;
        int end = name.length();
        while (start < end && Character.getType(name.charAt(start)) == Character.SPACE_SEPARATOR) {
            start++;
        }
        while (end > start && Character.getType(name.charAt(end - 1)) == Character.SPACE_SEPARATOR) {
            end--;
        }
        return name.substring(start, end);
    }

    public static int length(String value) {
        return value.codePointCount(0, value.length());
    }

    private static String normalize(String value, Pattern controls) {
        // Removing a control can bring a combining mark next to its base character.
        return Normalizer.normalize(controls.matcher(value).replaceAll(""), Normalizer.Form.NFC);
    }
}
