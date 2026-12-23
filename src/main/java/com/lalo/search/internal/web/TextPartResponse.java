package com.lalo.search.internal.web;

import com.lalo.search.internal.query.TextPart;

record TextPartResponse(String text, boolean match) {
    static TextPartResponse of(TextPart p) {
        return new TextPartResponse(p.text(), p.match());
    }

    @Override
    public String toString() {
        return "TextPartResponse[redacted]";
    }
}
