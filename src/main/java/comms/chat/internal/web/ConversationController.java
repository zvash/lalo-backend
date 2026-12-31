package comms.chat.internal.web;

import comms.chat.events.ConversationKind;
import comms.chat.internal.conversation.ConversationList;
import comms.chat.internal.conversation.DirectConversationService;
import comms.chat.internal.conversation.ReadStateService;
import comms.identity.*;
import comms.shared.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.*;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
class ConversationController {
    private final DirectConversationService conversations;

    private final ConversationList listing;

    private final ReadStateService reads;

    ConversationController(ReadStateService reads, DirectConversationService conversations, ConversationList listing) {
        this.reads = reads;
        this.listing = listing;
        this.conversations = conversations;
    }

    @Operation(
            operationId = "openDirectConversation",
            description =
                    "Returns your direct conversation or creates it. You can still open it after the other person leaves. Choosing yourself gives 400 VALIDATION_FAILED (SELF).")
    @ApiResponse(
            responseCode = "201",
            description = "A new DM. Location points to it.",
            headers = @Header(name = "Location", schema = @Schema(type = "string")),
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "200", description = "The existing DM.", useReturnTypeSchema = true)
    @RequiresWorkspace(WorkspacePermission.CHAT_USE)
    @ApiResponse(
            responseCode = "422",
            description = "NOT_ACTIVE_MEMBERS. Choose an active member for a new conversation.",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @NotIdempotent(reason = "Get or create. The unique pair index returns the same DM on every repeat.")
    @PostMapping(
            path = "/v1/workspaces/{workspaceId}/conversations/direct",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ConversationResponse> direct(
            CurrentUser me, @PathVariable UUID workspaceId, @Valid @RequestBody CreateDirectRequest request) {
        var opened = conversations.openDirect(new WorkspaceId(workspaceId), me.userId(), new UserId(request.userId()));
        var body = ConversationResponse.of(opened.conversation());
        return opened.created()
                ? ResponseEntity.created(URI.create("/v1/workspaces/" + workspaceId + "/conversations/" + body.id()))
                        .body(body)
                : ResponseEntity.ok(body);
    }

    @RequiresWorkspace(WorkspacePermission.CHAT_USE)
    @Operation(operationId = "getConversation")
    @GetMapping("/v1/workspaces/{workspaceId}/conversations/{id}")
    ConversationResponse get(
            CurrentUser me,
            @PathVariable UUID workspaceId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id) {
        return ConversationResponse.of(
                conversations.get(new WorkspaceId(workspaceId), me.userId(), ConversationIds.parse(id)));
    }

    @Operation(
            operationId = "listConversations",
            description = "Your conversations, newest message first. Conversations without messages come last. "
                    + "New messages can move a conversation above your cursor. Refresh from the first page.") // Q4 b
    @RequiresWorkspace(WorkspacePermission.CHAT_USE)
    @GetMapping("/v1/workspaces/{workspaceId}/conversations")
    CursorPage<ConversationResponse> list(
            CurrentUser me,
            @PathVariable UUID workspaceId,
            @ParameterObject @Valid CursorQuery query,
            @Parameter(schema = @Schema(allowableValues = {"DIRECT", "GROUP"}))
                    @RequestParam(required = false)
                    @Nullable
                    String kind) {
        var filter =
                switch (kind) {
                    case null -> null;
                    case "DIRECT", "GROUP" -> ConversationKind.valueOf(kind);
                    default ->
                        throw ApiException.validation(java.util.List.of(
                                new FieldViolation("kind", "INVALID_FORMAT", "Use DIRECT or GROUP.")));
                };
        var page =
                listing.page(new WorkspaceId(workspaceId), me.userId(), filter, query.cursor(), query.limitOrDefault());
        return new CursorPage<>(
                page.items().stream().map(ConversationResponse::of).toList(), page.nextCursor());
    }

    @Operation(
            operationId = "markConversationRead",
            description = "Marks messages up to lastReadSeq as read. Read state only moves forward. "
                    + "A value above lastSeq stores lastSeq. Only you can see your read state.")
    @RequiresWorkspace(WorkspacePermission.CHAT_USE)
    @PutMapping(
            path = "/v1/workspaces/{workspaceId}/conversations/{id}/read",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    ConversationResponse read(
            CurrentUser me,
            @PathVariable UUID workspaceId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id,
            @Valid @RequestBody ReadRequest request) {
        return ConversationResponse.of(reads.markRead(
                new WorkspaceId(workspaceId), me.userId(), ConversationIds.parse(id), request.lastReadSeq()));
    } // 200 with the caller's summary (Q6 d)
}
