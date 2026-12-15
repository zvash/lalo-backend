package com.lalo.chat.internal.web;

import com.lalo.shared.*;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

record EditMessageRequest(
        @Schema(maxLength = 10_000) @NotBlank @CodePointLength(max = 10_000)
        String text) {
    EditMessageRequest {
        text = Text.multiLine(text); // the same rules as a send (TRD 12.7, CHT-04)
    }

    @Override
    public String toString() {
        return "EditMessageRequest[text=<redacted>]";
    }
}
