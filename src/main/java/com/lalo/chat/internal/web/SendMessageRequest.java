package com.lalo.chat.internal.web;

import com.lalo.shared.*;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import java.util.UUID;

record SendMessageRequest(
        @NotNull UUID clientMessageId,

        @Schema(maxLength = 10_000) @NotBlank @CodePointLength(max = 10_000)
        String text) {
    SendMessageRequest {
        text = Text.multiLine(text); // TRD 12.7: LF line ends, no Cc controls except LF and TAB, NFC, spacing kept
    }

    @Override
    public String toString() {
        return "SendMessageRequest[clientMessageId=" + clientMessageId + ", text=<redacted>]";
    }
}
