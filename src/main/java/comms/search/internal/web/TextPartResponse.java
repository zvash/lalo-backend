package comms.search.internal.web;

import comms.search.internal.query.TextPart;

@io.swagger.v3.oas.annotations.media.Schema(requiredProperties = {"match", "text"})
record TextPartResponse(String text, boolean match) {
    static TextPartResponse of(TextPart p) {
        return new TextPartResponse(p.text(), p.match());
    }

    @Override
    public String toString() {
        return "TextPartResponse[redacted]";
    }
}
