package com.lalo.organizations.internal.web;

import com.lalo.identity.*;
import com.lalo.organizations.internal.invitation.*;
import com.lalo.shared.*;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

@RestController
class InvitationController {
    private final InvitationService service;
    private final InvitationQueries queries;

    InvitationController(InvitationService service, InvitationQueries queries) {
        this.service = service;
        this.queries = queries;
    }

    @Operation(
            description =
                    "Invites 1 to 50 email addresses with one role. Active members and addresses with a "
                            + "pending invitation are skipped and reported. Only Owners may invite Admins. Other callers receive 403 FORBIDDEN.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "Results in request order.",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "422",
            description = "INVITATION_BATCH_TOO_LARGE or IDEMPOTENCY_KEY_REUSED.",
            content =
                    @io.swagger.v3.oas.annotations.media.Content(
                            mediaType = "application/problem+json",
                            schema = @io.swagger.v3.oas.annotations.media.Schema(ref = "#/components/schemas/Problem")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "429",
            description = "RATE_LIMITED. Wait until all new invitations fit in the daily limit.",
            headers =
                    @io.swagger.v3.oas.annotations.headers.Header(
                            name = "Retry-After",
                            schema = @io.swagger.v3.oas.annotations.media.Schema(type = "integer")),
            content =
                    @io.swagger.v3.oas.annotations.media.Content(
                            mediaType = "application/problem+json",
                            schema = @io.swagger.v3.oas.annotations.media.Schema(ref = "#/components/schemas/Problem")))
    @RequiresPermission(Permission.MEMBER_INVITE)
    @Idempotent(replayAccess = InvitationReplayAccess.class)
    @PostMapping(path = "/v1/orgs/{orgId}/invitations", consumes = MediaType.APPLICATION_JSON_VALUE)
    InviteResponse invite(CurrentUser me, @PathVariable UUID orgId, @Valid @RequestBody InviteRequest request) {
        return new InviteResponse(
                request.role(),
                service.invite(me.userId(), new OrgId(orgId), request.emails(), request.role()).stream()
                        .map(InviteResponse.Item::of)
                        .toList());
    }

    @RequiresPermission(Permission.INVITATION_MANAGE)
    @GetMapping("/v1/orgs/{orgId}/invitations")
    CursorPage<InvitationResponse> list(
            CurrentUser me,
            @PathVariable UUID orgId,
            @ParameterObject @Valid CursorQuery query,
            @RequestParam(required = false) @Nullable InvitationStatus status) {
        return queries.page(new OrgId(orgId), status, query, InvitationResponse::of);
    }
}
