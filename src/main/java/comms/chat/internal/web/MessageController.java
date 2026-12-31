package comms.chat.internal.web;

import comms.chat.internal.message.MessageChangeService;
import comms.chat.internal.message.MessageHistory;
import comms.chat.internal.message.MessageService;
import comms.identity.*;
import comms.shared.*;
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

    private final MessageChangeService changes;

    MessageController(MessageChangeService changes, MessageService messages, MessageHistory history) {
        this.messages = messages;
        this.changes = changes;
        this.history = history;
    }

    @Operation(
            operationId = "listMessages",
            description =
                    "Read messages newest first, or oldest first when afterSeq is set. Both bounds are exclusive. To fill a gap, advance afterSeq to the last returned sequence and keep beforeSeq fixed.")
    @RequiresWorkspace(WorkspacePermission.CHAT_USE)
    @GetMapping("/v1/workspaces/{workspaceId}/conversations/{id}/messages")
    MessagePageResponse history(
            CurrentUser me,
            @PathVariable UUID workspaceId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id,
            @ParameterObject @Valid HistoryQuery query) {
        return MessagePageResponse.of(history.page(
                new WorkspaceId(workspaceId),
                ConversationIds.parse(id),
                me.userId(),
                query.beforeSeq(),
                query.afterSeq(),
                query.limitOrDefault()));
    }

    @Operation(
            operationId = "sendMessage",
            description =
                    "Send plain text in UTF-8. Leave non-ASCII characters unescaped to stay within the request size limit. Reuse the clientMessageId to retrieve an earlier send, even if the new text differs.")
    @ApiResponse(responseCode = "201", description = "The new message.", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "200", description = "The stored message.", useReturnTypeSchema = true)
    @ApiResponse(
            responseCode = "409",
            description = "PARTICIPANT_NOT_ACTIVE. The other person has left the workspace.",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @RequiresWorkspace(WorkspacePermission.CHAT_USE)
    @NotIdempotent(reason = "clientMessageId deduplicates sends in the database (TRD 8.3).")
    @RateLimited("message-send")
    @PostMapping(
            path = "/v1/workspaces/{workspaceId}/conversations/{id}/messages",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<MessageResponse> send(
            CurrentUser me,
            @PathVariable UUID workspaceId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id,
            @Valid @RequestBody SendMessageRequest request) {
        var sent = messages.send(
                new WorkspaceId(workspaceId),
                me.userId(),
                ConversationIds.parse(id),
                request.clientMessageId(),
                request.text());
        return ResponseEntity.status(sent.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(MessageResponse.of(sent.message()));
    }

    @ApiResponse(
            responseCode = "409",
            description = "MESSAGE_DELETED. This message was deleted.",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @Operation(
            operationId = "editMessage",
            description = "Changes the text of your own message. The same text rules as a send apply. "
                    + "Apps show the label \"edited\" when editedAt is set.")
    @RateLimited("message-send") // Q11 b
    @RequiresWorkspace(WorkspacePermission.CHAT_USE)
    @ApiResponse(responseCode = "200", description = "The current message.", useReturnTypeSchema = true)
    @PatchMapping(
            path = "/v1/workspaces/{workspaceId}/conversations/{id}/messages/{messageId}",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    MessageResponse edit(
            CurrentUser me,
            @PathVariable UUID workspaceId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String messageId,
            @Valid @RequestBody EditMessageRequest request) {
        return MessageResponse.of(changes.edit(
                new WorkspaceId(workspaceId),
                me.userId(),
                ConversationIds.parse(id),
                ConversationIds.parse(messageId, "messageId"),
                request.text()));
    }

    @Operation(
            operationId = "deleteMessage",
            description = "Deletes the text of your own message. The message keeps its place. "
                    + "Apps show \"This message was deleted\" when deletedAt is set.")
    @RateLimited("message-send") // Q11 b
    @RequiresWorkspace(WorkspacePermission.CHAT_USE)
    @DeleteMapping("/v1/workspaces/{workspaceId}/conversations/{id}/messages/{messageId}")
    MessageResponse delete(
            CurrentUser me,
            @PathVariable UUID workspaceId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String messageId) {
        return MessageResponse.of(changes.delete(
                new WorkspaceId(workspaceId),
                me.userId(),
                ConversationIds.parse(id),
                ConversationIds.parse(messageId, "messageId")));
    } // 200 with the tombstone (Q8 a)
}
