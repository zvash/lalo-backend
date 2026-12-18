package com.lalo.chat.internal.web;

import com.lalo.shared.CodePointLength;
import com.lalo.shared.Text;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

record CreateGroupRequest(
        @Schema(maxLength = 80) @NotBlank @CodePointLength(max = 80) @Pattern(regexp = Text.SINGLE_LINE_PATTERN)
        String name,

        @NotNull @Size(min = 1) List<@NotNull UUID> memberIds) { // SELF and DUPLICATE: Q2 b, c
    CreateGroupRequest {
        name = Text.singleLine(name);
    }

    @Override
    public String toString() {
        return "CreateGroupRequest[members=" + (memberIds == null ? 0 : memberIds.size()) + ", name=<redacted>]";
    }
}
