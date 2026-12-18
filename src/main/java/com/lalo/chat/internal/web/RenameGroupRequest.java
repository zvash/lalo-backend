package com.lalo.chat.internal.web;

import com.lalo.chat.events.*;
import com.lalo.chat.internal.group.*;
import com.lalo.identity.*;
import com.lalo.shared.*;
import io.swagger.v3.oas.annotations.*;
import io.swagger.v3.oas.annotations.media.*;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

record RenameGroupRequest(
        @Schema(maxLength = 80) @NotBlank @CodePointLength(max = 80) @Pattern(regexp = Text.SINGLE_LINE_PATTERN)
        String name) {
    RenameGroupRequest {
        name = Text.singleLine(name);
    }

    @Override
    public String toString() {
        return "RenameGroupRequest[<redacted>]";
    }
}
