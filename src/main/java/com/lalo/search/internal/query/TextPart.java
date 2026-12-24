package com.lalo.search.internal.query;

/** One run of a highlighted fragment (Q2). */
public record TextPart(String text, boolean match) {
    @Override
    public String toString() {
        return "TextPart[length=" + text.length() + ", match=" + match + "]";
    }
}
