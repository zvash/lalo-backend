package com.lalo.organizations.internal.organization;

import org.jspecify.annotations.Nullable;

/** Q2: lower-case ASCII letters and digits in groups joined by single hyphens, 3–40 characters. */
public final class Slug {
    private Slug() {}

    public static final String PATTERN = "[a-z0-9]+(-[a-z0-9]+)*";

    /** Trims spaces and lower-cases only A–Z, so other characters still fail the pattern. */
    public static @Nullable String normalize(@Nullable String value) {
        if (value == null) return null;
        int start = 0, end = value.length();
        while (start < end && Character.getType(value.charAt(start)) == Character.SPACE_SEPARATOR) start++;
        while (end > start && Character.getType(value.charAt(end - 1)) == Character.SPACE_SEPARATOR) end--;
        StringBuilder result = new StringBuilder();
        for (int i = start; i < end; i++) {
            char c = value.charAt(i);
            result.append(c >= 'A' && c <= 'Z' ? (char) (c + 32) : c);
        }
        return result.toString();
    }
}
