package com.lalo.organizations.internal.web;

import com.lalo.identity.CurrentUser;
import com.lalo.identity.Permission;
import com.lalo.identity.RequiresPermission;
import com.lalo.organizations.internal.membership.MemberQueries;
import com.lalo.organizations.internal.membership.MembershipService;
import com.lalo.organizations.internal.organization.OrganizationService;
import com.lalo.shared.CursorPage;
import com.lalo.shared.CursorQuery;
import com.lalo.shared.Idempotent;
import com.lalo.shared.NotIdempotent;
import com.lalo.shared.OrgId;
import com.lalo.shared.RateLimited;
import io.swagger.v3.oas.annotations.Operation;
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
            description = "Creates an organization with the caller as Owner. A duplicate slug returns 409 SLUG_TAKEN.")
    @ResponseStatus(HttpStatus.CREATED)
    @PostMapping(path = "/v1/orgs", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Idempotent(replayAccess = OrganizationReplayAccess.class)
    @RateLimited("org-create")
    ResponseEntity<OrganizationResponse> create(CurrentUser me, @Valid @RequestBody CreateOrganizationRequest request) {
        var created = organizations.create(me.userId(), request.toNew());
        return ResponseEntity.created(URI.create("/v1/orgs/" + created.id())).body(OrganizationResponse.of(created));
    }

    @GetMapping("/v1/orgs")
    CursorPage<MyOrganizationResponse> mine(CurrentUser me, @ParameterObject @Valid CursorQuery query) {
        return members.mine(
                me.userId(),
                query,
                row -> new MyOrganizationResponse(row.id(), row.name(), row.slug(), row.role(), row.joinedAt()));
    }

    @RequiresPermission(Permission.ORG_READ)
    @GetMapping("/v1/orgs/{orgId}")
    OrganizationResponse get(CurrentUser me, @PathVariable UUID orgId) {
        return OrganizationResponse.of(organizations.get(me.userId(), new OrgId(orgId)));
    }

    @RequiresPermission(Permission.ORG_UPDATE)
    @PatchMapping(path = "/v1/orgs/{orgId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    OrganizationResponse update(
            CurrentUser me, @PathVariable UUID orgId, @Valid @RequestBody UpdateOrganizationRequest request) {
        return OrganizationResponse.of(organizations.update(me.userId(), new OrgId(orgId), request.changes()));
    }

    @RequiresPermission(Permission.ORG_LEAVE)
    @NotIdempotent(reason = "A repeated leave gets 403 NOT_A_MEMBER from the permission check.")
    @PostMapping("/v1/orgs/{orgId}/leave")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    ResponseEntity<Void> leave(CurrentUser me, @PathVariable UUID orgId) {
        service.leave(me.userId(), new OrgId(orgId));
        return ResponseEntity.noContent().build();
    }
}
