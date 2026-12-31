package comms.organizations.internal.web;

import comms.identity.AccessPolicy;
import comms.identity.CurrentUser;
import comms.identity.RequiresWorkspace;
import comms.identity.WorkspacePermission;
import comms.organizations.internal.membership.MemberQueries;
import comms.organizations.internal.membership.MemberStatus;
import comms.organizations.internal.membership.MembershipService;
import comms.shared.ApiException;
import comms.shared.CommonErrorCode;
import comms.shared.CursorPage;
import comms.shared.CursorQuery;
import comms.shared.FieldViolation;
import comms.shared.UserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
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
class MemberController {
    private final MemberQueries members;
    private final AccessPolicy access;

    private final MembershipService service;

    MemberController(MemberQueries members, AccessPolicy access, MembershipService service) {
        this.service = service;
        this.members = members;
        this.access = access;
    }

    @Operation(
            operationId = "listWorkspaceMembers",
            description =
                    "Member details require MEMBER_DETAILS_READ. Members see active users only. Owners and Admins see all statuses by default.")
    @ApiResponse(responseCode = "200", description = "Members in user ID order.", useReturnTypeSchema = true)
    @ApiResponse(
            responseCode = "403",
            description = "FORBIDDEN when a Member requests LEFT or REMOVED.",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @RequiresWorkspace(WorkspacePermission.WORKSPACE_READ)
    @GetMapping("/v1/workspaces/{workspaceId}/members")
    CursorPage<MemberResponse> list(
            CurrentUser me,
            @PathVariable UUID workspaceId,
            @ParameterObject @Valid CursorQuery query,
            @RequestParam(required = false) @Nullable MemberStatus status) {
        var workspace = new comms.shared.WorkspaceId(workspaceId);
        boolean details = access.allows(
                me.userId(),
                new comms.shared.WorkspaceId(workspaceId),
                WorkspacePermission.MEMBER_DETAILS_READ); // TRD 12.3, Q14
        if (!details && status != null && status != MemberStatus.ACTIVE)
            throw new ApiException(CommonErrorCode.FORBIDDEN);
        return members.page(
                workspace, details ? status : MemberStatus.ACTIVE, query, row -> MemberResponse.of(row, details));
    }

    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(
            responseCode = "404",
            description = "MEMBER_NOT_FOUND.",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @ApiResponse(
            responseCode = "409",
            description = "LAST_OWNER.",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @RequiresWorkspace(WorkspacePermission.ROLE_CHANGE)
    @Operation(operationId = "changeMemberRole")
    @PatchMapping(path = "/v1/workspaces/{workspaceId}/members/{userId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    MemberResponse changeRole(
            CurrentUser me,
            @PathVariable UUID workspaceId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String userId,
            @Valid @RequestBody ChangeRoleRequest request) {
        return MemberResponse.of(
                service.changeRole(
                        me.userId(), new comms.shared.WorkspaceId(workspaceId), parseUser(userId), request.role()),
                true);
    }

    @ApiResponse(responseCode = "204", description = "No Content")
    @ApiResponse(
            responseCode = "404",
            description = "MEMBER_NOT_FOUND.",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @ApiResponse(
            responseCode = "409",
            description = "CANNOT_REMOVE_SELF or LAST_OWNER.",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @RequiresWorkspace(WorkspacePermission.MEMBER_REMOVE)
    @Operation(operationId = "removeWorkspaceMember")
    @DeleteMapping("/v1/workspaces/{workspaceId}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    ResponseEntity<Void> remove(
            CurrentUser me,
            @PathVariable UUID workspaceId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String userId) {
        service.remove(me.userId(), new comms.shared.WorkspaceId(workspaceId), parseUser(userId));
        return ResponseEntity.noContent().build();
    }

    private static UserId parseUser(String userId) {
        try {
            var id = UUID.fromString(userId);
            if (id.toString().equalsIgnoreCase(userId)) return new UserId(id);
        } catch (IllegalArgumentException ignored) {
            /* Use the same error for every malformed UUID. */
        }
        throw ApiException.validation(
                java.util.List.of(new FieldViolation("userId", "INVALID_FORMAT", "Use the correct format.")));
    }

    @ApiResponse(responseCode = "200", description = "Your names in this workspace.", useReturnTypeSchema = true)
    @ApiResponse(
            responseCode = "409",
            description = "USERNAME_TAKEN",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @ApiResponse(
            responseCode = "415",
            description = "UNSUPPORTED_MEDIA_TYPE",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @RequiresWorkspace(WorkspacePermission.OWN_NAMES_UPDATE)
    @comms.shared.RateLimited("member-names")
    @Operation(operationId = "updateOwnNames")
    @PatchMapping(path = "/v1/workspaces/{workspaceId}/members/me", consumes = MediaType.APPLICATION_JSON_VALUE)
    MemberNamesResponse updateOwnNames(
            CurrentUser me, @PathVariable UUID workspaceId, @Valid @RequestBody UpdateOwnNamesRequest request) {
        return MemberNamesResponse.of(
                me.userId(),
                service.updateOwnNames(me.userId(), new comms.shared.WorkspaceId(workspaceId), request.changes()));
    }
}
