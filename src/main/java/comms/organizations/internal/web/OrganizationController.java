package comms.organizations.internal.web;

import comms.identity.CurrentUser;
import comms.identity.OrgPermission;
import comms.identity.RequiresOrg;
import comms.identity.RequiresWorkspace;
import comms.identity.WorkspacePermission;
import comms.organizations.internal.membership.MemberQueries;
import comms.organizations.internal.membership.MembershipService;
import comms.organizations.internal.organization.OrganizationService;
import comms.shared.CursorPage;
import comms.shared.CursorQuery;
import comms.shared.Idempotent;
import comms.shared.NotIdempotent;
import comms.shared.OrgId;
import comms.shared.RateLimited;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
class OrganizationController {
    private final OrganizationService organizations;
    private final MemberQueries members;

    private final MembershipService service;

    OrganizationController(OrganizationService organizations, MemberQueries members, MembershipService service) {
        this.service = service;
        this.organizations = organizations;
        this.members = members;
    }

    @Operation(
            operationId = "createOrganization",
            description = "Creates an organization with the caller as Owner. A duplicate slug returns 409 SLUG_TAKEN.")
    @ApiResponse(responseCode = "201", description = "Created", useReturnTypeSchema = true)
    @ApiResponse(
            responseCode = "409",
            description = "SLUG_TAKEN or IDEMPOTENCY_KEY_IN_USE.",
            headers =
                    @Header(
                            name = "Retry-After",
                            description = "Seconds to wait before retrying.",
                            schema = @Schema(type = "integer", format = "int32", minimum = "1")),
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @ResponseStatus(HttpStatus.CREATED)
    @PostMapping(path = "/v1/orgs", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Idempotent(replayAccess = OrganizationReplayAccess.class)
    @RateLimited("org-create")
    ResponseEntity<OrganizationResponse> create(CurrentUser me, @Valid @RequestBody CreateOrganizationRequest request) {
        var created = organizations.create(me.userId(), request.toNew());
        return ResponseEntity.created(URI.create("/v1/orgs/" + created.id())).body(OrganizationResponse.of(created));
    }

    @Operation(operationId = "listMyOrganizations")
    @GetMapping("/v1/orgs")
    CursorPage<MyOrganizationResponse> mine(CurrentUser me, @ParameterObject @Valid CursorQuery query) {
        return members.mine(
                me.userId(),
                query,
                row -> new MyOrganizationResponse(row.id(), row.name(), row.slug(), row.role(), row.joinedAt()));
    }

    @RequiresOrg(OrgPermission.ORG_READ)
    @Operation(operationId = "getOrganization")
    @GetMapping("/v1/orgs/{orgId}")
    OrganizationResponse get(CurrentUser me, @PathVariable UUID orgId) {
        return OrganizationResponse.of(organizations.get(me.userId(), new OrgId(orgId)));
    }

    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(
            responseCode = "409",
            description = "SLUG_TAKEN.",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @RequiresOrg(OrgPermission.ORG_UPDATE)
    @Operation(operationId = "updateOrganization")
    @PatchMapping(path = "/v1/orgs/{orgId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    OrganizationResponse update(
            CurrentUser me, @PathVariable UUID orgId, @Valid @RequestBody UpdateOrganizationRequest request) {
        return OrganizationResponse.of(organizations.update(me.userId(), new OrgId(orgId), request.changes()));
    }

    @ApiResponse(responseCode = "204", description = "No Content")
    @ApiResponse(
            responseCode = "409",
            description = "LAST_OWNER.",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @RequiresWorkspace(WorkspacePermission.WORKSPACE_LEAVE)
    @NotIdempotent(reason = "A repeated leave gets 403 NOT_A_MEMBER from the permission check.")
    @Operation(operationId = "leaveWorkspace")
    @PostMapping("/v1/workspaces/{workspaceId}/leave")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    ResponseEntity<Void> leave(CurrentUser me, @PathVariable UUID workspaceId) {
        service.leave(me.userId(), new comms.shared.WorkspaceId(workspaceId));
        return ResponseEntity.noContent().build();
    }
}
