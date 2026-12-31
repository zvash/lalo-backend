package comms.organizations.internal.web;

import comms.identity.CurrentUser;
import comms.organizations.internal.invitation.*;
import comms.shared.*;
import io.swagger.v3.oas.annotations.*;
import io.swagger.v3.oas.annotations.media.*;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.web.bind.annotation.*;

@RestController
class InvitationTokenController {
    private final InvitationQueries queries;
    private final InvitationService service;

    InvitationTokenController(InvitationQueries queries, InvitationService service) {
        this.queries = queries;
        this.service = service;
    }

    @ApiResponse(responseCode = "200", description = "Success.", useReturnTypeSchema = true)
    @ApiResponse(
            responseCode = "404",
            description = "INVITATION_NOT_FOUND",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @ApiResponse(
            responseCode = "409",
            description = "INVITATION_ALREADY_USED",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @ApiResponse(
            responseCode = "410",
            description = "INVITATION_EXPIRED",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @Operation(
            operationId = "previewInvitation",
            description = "Public. Shows the organization name, inviter display name and expiry only (ORG-06).")
    @RateLimited("invitation-preview")
    @GetMapping("/v1/invitations/{token}")
    InvitationPreviewResponse preview(
            @Parameter(
                            description = "Secret from the invitation email. Do not log it.",
                            schema = @Schema(pattern = "^[A-Za-z0-9_-]{43}$"))
                    @PathVariable
                    String token) {
        var match = queries.preview(token);
        return new InvitationPreviewResponse(match.organizationName(), match.inviterName(), match.expiresAt());
    }

    @ApiResponse(responseCode = "200", description = "Success.", useReturnTypeSchema = true)
    @ApiResponse(
            responseCode = "403",
            description = "INVITATION_EMAIL_MISMATCH",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @ApiResponse(
            responseCode = "404",
            description = "INVITATION_NOT_FOUND",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @ApiResponse(
            responseCode = "409",
            description = "INVITATION_ALREADY_USED, MEMBER_LIMIT_REACHED or USERNAME_TAKEN",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @ApiResponse(
            responseCode = "410",
            description = "INVITATION_EXPIRED",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @NotIdempotent(reason = "Accepting again with the same account returns the current membership.")
    @Operation(operationId = "acceptInvitation")
    @PostMapping("/v1/invitations/{token}/accept")
    OrganizationResponse accept(
            CurrentUser me,
            @Parameter(
                            description = "Secret from the invitation email. Do not log it.",
                            schema = @Schema(pattern = "^[A-Za-z0-9_-]{43}$"))
                    @PathVariable
                    String token,
            @org.springframework.web.bind.annotation.RequestBody(required = false)
                    @jakarta.validation.Valid
                    @org.jspecify.annotations.Nullable
                    AcceptInvitationRequest body) {
        return OrganizationResponse.of(service.accept(me, token, body == null ? null : body.username()));
    }
}
