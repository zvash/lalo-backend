package com.lalo.chat.internal.web;

import com.lalo.chat.internal.message.MessageService;
import com.lalo.identity.*;
import com.lalo.shared.*;
import io.swagger.v3.oas.annotations.*;
import io.swagger.v3.oas.annotations.media.*;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
class MessageController {
    private final MessageService messages;

    MessageController(MessageService messages) {
        this.messages = messages;
    }

    @Operation(
            description =
                    "Send plain text in UTF-8. Leave non-ASCII characters unescaped to stay within the request size limit. Reuse the clientMessageId to retrieve an earlier send, even if the new text differs.")
    @ApiResponse(responseCode = "201", description = "The new message.", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "200", description = "The stored message.", useReturnTypeSchema = true)
    @ApiResponse(
            responseCode = "409",
            description = "PARTICIPANT_NOT_ACTIVE. The other person has left the organization.",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @RequiresPermission(Permission.CHAT_USE)
    @NotIdempotent(reason = "clientMessageId deduplicates sends in the database (TRD 8.3).")
    @PostMapping(path = "/v1/orgs/{orgId}/conversations/{id}/messages", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<MessageResponse> send(
            CurrentUser me,
            @PathVariable UUID orgId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id,
            @Valid @RequestBody SendMessageRequest request) {
        var sent = messages.send(
                new OrgId(orgId), me.userId(), ConversationIds.parse(id), request.clientMessageId(), request.text());
        return ResponseEntity.status(sent.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(MessageResponse.of(sent.message()));
    }
}
