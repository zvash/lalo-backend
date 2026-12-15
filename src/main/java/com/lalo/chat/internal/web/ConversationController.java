package com.lalo.chat.internal.web;

import com.lalo.chat.internal.conversation.DirectConversationService;
import com.lalo.identity.*;
import com.lalo.shared.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.*;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
class ConversationController {
    private final DirectConversationService conversations;

    ConversationController(DirectConversationService conversations) {
        this.conversations = conversations;
    }

    @Operation(
            description =
                    "Returns your direct conversation or creates it. You can still open it after the other person leaves. Choosing yourself gives 400 VALIDATION_FAILED (SELF).")
    @ApiResponse(
            responseCode = "201",
            description = "A new DM. Location points to it.",
            headers = @Header(name = "Location", schema = @Schema(type = "string")),
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "200", description = "The existing DM.", useReturnTypeSchema = true)
    @RequiresPermission(Permission.CHAT_USE)
    @ApiResponse(
            responseCode = "422",
            description = "NOT_ACTIVE_MEMBERS. Choose an active member for a new conversation.",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @NotIdempotent(reason = "Get or create. The unique pair index returns the same DM on every repeat.")
    @PostMapping(path = "/v1/orgs/{orgId}/conversations/direct", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ConversationResponse> direct(
            CurrentUser me, @PathVariable UUID orgId, @Valid @RequestBody CreateDirectRequest request) {
        var opened = conversations.openDirect(new OrgId(orgId), me.userId(), new UserId(request.userId()));
        var body = ConversationResponse.of(opened.conversation());
        return opened.created()
                ? ResponseEntity.created(URI.create("/v1/orgs/" + orgId + "/conversations/" + body.id()))
                        .body(body)
                : ResponseEntity.ok(body);
    }

    @RequiresPermission(Permission.CHAT_USE)
    @GetMapping("/v1/orgs/{orgId}/conversations/{id}")
    ConversationResponse get(
            CurrentUser me,
            @PathVariable UUID orgId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id) {
        return ConversationResponse.of(conversations.get(new OrgId(orgId), me.userId(), ConversationIds.parse(id)));
    }
}
