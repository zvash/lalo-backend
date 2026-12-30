package comms.chat.internal.web;

import comms.shared.CodePointLength;
import comms.shared.Text;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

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
