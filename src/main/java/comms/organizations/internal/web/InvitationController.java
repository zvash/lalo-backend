package comms.organizations.internal.web;

import comms.identity.*;
import comms.organizations.internal.invitation.*;
import comms.shared.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.*;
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
            operationId = "inviteMembers",
            description =
                    "Invites 1 to 50 email addresses with one role. Active members and addresses with a "
                            + "pending invitation are skipped and reported. Only Owners may invite Admins. Other callers receive 403 FORBIDDEN.")
    @ApiResponse(responseCode = "200", description = "Results in request order.", useReturnTypeSchema = true)
    @ApiResponse(
            responseCode = "422",
            description = "INVITATION_BATCH_TOO_LARGE or IDEMPOTENCY_KEY_REUSED.",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @ApiResponse(
            responseCode = "429",
            description = "RATE_LIMITED. Wait until all new invitations fit in the daily limit.",
            headers = @Header(name = "Retry-After", schema = @Schema(type = "integer")),
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @ApiResponse(
            responseCode = "409",
            description = "MEMBER_LIMIT_REACHED or IDEMPOTENCY_KEY_IN_USE.",
            headers = @Header(name = "Retry-After", schema = @Schema(type = "integer")),
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @RequiresOrg(OrgPermission.MEMBER_INVITE)
    @Idempotent(replayAccess = InvitationReplayAccess.class)
    @PostMapping(path = "/v1/orgs/{orgId}/invitations", consumes = MediaType.APPLICATION_JSON_VALUE)
    InviteResponse invite(CurrentUser me, @PathVariable UUID orgId, @Valid @RequestBody InviteRequest request) {
        return new InviteResponse(
                request.role(),
                service.invite(me.userId(), new OrgId(orgId), request.emails(), request.role()).stream()
                        .map(InviteResponse.Item::of)
                        .toList());
    }

    @RequiresOrg(OrgPermission.INVITATION_MANAGE)
    @Operation(operationId = "listInvitations")
    @GetMapping("/v1/orgs/{orgId}/invitations")
    CursorPage<InvitationResponse> list(
            CurrentUser me,
            @PathVariable UUID orgId,
            @ParameterObject @Valid CursorQuery query,
            @RequestParam(required = false) @Nullable InvitationStatus status) {
        return queries.page(new OrgId(orgId), status, query, InvitationResponse::of);
    }

    @Operation(
            operationId = "resendInvitation",
            description =
                    "Sends a new link. The old link stops working. Resending an Admin invitation also requires ADMIN_INVITE.")
    @RequiresOrg(OrgPermission.INVITATION_MANAGE)
    @ApiResponse(responseCode = "200", description = "Renewed invitation.", useReturnTypeSchema = true)
    @ApiResponse(
            responseCode = "404",
            description = "INVITATION_NOT_FOUND.",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @ApiResponse(
            responseCode = "409",
            description = "INVITATION_NOT_PENDING, INVITATION_SEND_LIMIT or IDEMPOTENCY_KEY_IN_USE.",
            headers = @Header(name = "Retry-After", schema = @Schema(type = "integer")),
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @ApiResponse(
            responseCode = "429",
            description = "RATE_LIMITED. Wait five minutes between sends.",
            headers = @Header(name = "Retry-After", schema = @Schema(type = "integer")),
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @Idempotent(replayAccess = InvitationReplayAccess.class)
    @PostMapping("/v1/orgs/{orgId}/invitations/{id}/resend")
    InvitationResponse resend(
            CurrentUser me,
            @PathVariable UUID orgId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id) {
        return InvitationResponse.of(service.resend(me.userId(), new OrgId(orgId), parseId(id)));
    }

    @RequiresOrg(OrgPermission.INVITATION_MANAGE)
    @ApiResponse(responseCode = "204", description = "The invitation is no longer pending.")
    @ApiResponse(
            responseCode = "404",
            description = "INVITATION_NOT_FOUND.",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @ApiResponse(
            responseCode = "409",
            description = "INVITATION_NOT_PENDING.",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @Operation(operationId = "revokeInvitation")
    @DeleteMapping("/v1/orgs/{orgId}/invitations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    ResponseEntity<Void> revoke(
            CurrentUser me,
            @PathVariable UUID orgId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id) {
        service.revoke(me.userId(), new OrgId(orgId), parseId(id));
        return ResponseEntity.noContent().build();
    }

    static UUID parseId(String value) {
        try {
            var id = UUID.fromString(value);
            if (id.toString().equalsIgnoreCase(value)) return id;
        } catch (IllegalArgumentException ignored) {
        }
        throw ApiException.validation(
                java.util.List.of(new FieldViolation("id", "INVALID_FORMAT", "Use the correct format.")));
    }
}
