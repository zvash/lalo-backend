package com.lalo.organizations.internal.web;

import com.lalo.identity.AccessPolicy;
import com.lalo.identity.CurrentUser;
import com.lalo.identity.Permission;
import com.lalo.identity.RequiresPermission;
import com.lalo.organizations.internal.membership.MemberQueries;
import com.lalo.organizations.internal.membership.MemberStatus;
import com.lalo.organizations.internal.membership.MembershipService;
import com.lalo.shared.ApiException;
import com.lalo.shared.CommonErrorCode;
import com.lalo.shared.CursorPage;
import com.lalo.shared.CursorQuery;
import com.lalo.shared.FieldViolation;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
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
    @RequiresPermission(Permission.ORG_READ)
    @GetMapping("/v1/orgs/{orgId}/members")
    CursorPage<MemberResponse> list(
            CurrentUser me,
            @PathVariable UUID orgId,
            @ParameterObject @Valid CursorQuery query,
            @RequestParam(required = false) @Nullable MemberStatus status) {
        var org = new OrgId(orgId);
        boolean details = access.allows(me.userId(), org, Permission.MEMBER_DETAILS_READ); // TRD 12.3, Q14
        if (!details && status != null && status != MemberStatus.ACTIVE)
            throw new ApiException(CommonErrorCode.FORBIDDEN);
        return members.page(org, details ? status : MemberStatus.ACTIVE, query, row -> MemberResponse.of(row, details));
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
    @RequiresPermission(Permission.ROLE_CHANGE)
    @PatchMapping(path = "/v1/orgs/{orgId}/members/{userId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    MemberResponse changeRole(
            CurrentUser me,
            @PathVariable UUID orgId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String userId,
            @Valid @RequestBody ChangeRoleRequest request) {
        return MemberResponse.of(
                service.changeRole(me.userId(), new OrgId(orgId), parseUser(userId), request.role()), true);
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
    @RequiresPermission(Permission.MEMBER_REMOVE)
    @DeleteMapping("/v1/orgs/{orgId}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    ResponseEntity<Void> remove(
            CurrentUser me,
            @PathVariable UUID orgId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String userId) {
        service.remove(me.userId(), new OrgId(orgId), parseUser(userId));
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

    @ApiResponse(responseCode = "200", description = "Your names in this organization.", useReturnTypeSchema = true)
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
    @RequiresPermission(Permission.OWN_NAMES_UPDATE)
    @com.lalo.shared.RateLimited("member-names")
    @PatchMapping(path = "/v1/orgs/{orgId}/members/me", consumes = MediaType.APPLICATION_JSON_VALUE)
    MemberNamesResponse updateOwnNames(
            CurrentUser me, @PathVariable UUID orgId, @Valid @RequestBody UpdateOwnNamesRequest request) {
        return MemberNamesResponse.of(
                me.userId(), service.updateOwnNames(me.userId(), new OrgId(orgId), request.changes()));
    }
}
