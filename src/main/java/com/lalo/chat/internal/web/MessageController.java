package com.lalo.chat.internal.web;

import com.lalo.chat.internal.message.MessageHistory;
import com.lalo.chat.internal.message.MessageService;
import com.lalo.identity.*;
import com.lalo.shared.*;
import io.swagger.v3.oas.annotations.*;
import io.swagger.v3.oas.annotations.media.*;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
class MessageController {
    private final MessageService messages;
    private final MessageHistory history;

    MessageController(MessageService messages, MessageHistory history) {
        this.messages = messages;
        this.history = history;
    }

    @Operation(
            description =
                    "Read messages newest first, or oldest first when afterSeq is set. Both bounds are exclusive. To fill a gap, advance afterSeq to the last returned sequence and keep beforeSeq fixed.")
    @RequiresPermission(Permission.CHAT_USE)
    @GetMapping("/v1/orgs/{orgId}/conversations/{id}/messages")
    MessagePageResponse history(
            CurrentUser me,
            @PathVariable UUID orgId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id,
            @ParameterObject @Valid HistoryQuery query) {
        return MessagePageResponse.of(history.page(
                new OrgId(orgId),
                ConversationIds.parse(id),
                me.userId(),
                query.beforeSeq(),
                query.afterSeq(),
                query.limitOrDefault()));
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
    @RateLimited("message-send")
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
