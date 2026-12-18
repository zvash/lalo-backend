package com.lalo.chat.internal.web;

import com.lalo.chat.events.*;
import com.lalo.chat.internal.group.*;
import com.lalo.identity.*;
import com.lalo.shared.*;
import io.swagger.v3.oas.annotations.*;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.*;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.net.URI;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
class GroupController {
    private final GroupService groups;
    private final GroupMembers listing;

    private final RateLimiter limiter;

    GroupController(GroupService groups, GroupMembers listing, RateLimiter limiter) {
        this.limiter = limiter;
        this.groups = groups;
        this.listing = listing;
    }

    static List<UserId> validateIds(String field, List<UUID> values, @Nullable UserId creator) {
        var seen = new HashSet<UUID>();
        var errors = new ArrayList<FieldViolation>();
        for (int i = 0; i < values.size(); i++) {
            var value = values.get(i);
            var path = field + "[" + i + "]";
            if (!seen.add(value)) errors.add(new FieldViolation(path, "DUPLICATE", "Choose each person once."));
            else if (creator != null && creator.value().equals(value))
                errors.add(new FieldViolation(path, "SELF", "Choose other people."));
        }
        if (!errors.isEmpty()) throw ApiException.validation(errors);
        return values.stream().map(UserId::new).toList();
    }

    @ApiResponse(
            responseCode = "201",
            description = "The new group.",
            headers = @Header(name = "Location", schema = @Schema(type = "string")),
            useReturnTypeSchema = true)
    @Operation(description = "Creates a group with you as the group creator and 1 or more other active members.")
    @RequiresPermission(Permission.CHAT_USE)
    @Idempotent(replayAccess = GroupReplayAccess.class)
    @RateLimited("group-create")
    @PostMapping(path = "/v1/orgs/{orgId}/conversations/groups", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ConversationResponse> create(
            CurrentUser me, @PathVariable UUID orgId, @Valid @RequestBody CreateGroupRequest request) {
        var body = ConversationResponse.of(groups.create(
                new OrgId(orgId),
                me.userId(),
                request.name(),
                validateIds("memberIds", request.memberIds(), me.userId())));
        return ResponseEntity.created(URI.create("/v1/orgs/" + orgId + "/conversations/" + body.id()))
                .body(body);
    }

    @RequiresPermission(Permission.CHAT_USE)
    @ApiResponse(
            responseCode = "409",
            description = "NOT_A_GROUP",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @GetMapping("/v1/orgs/{orgId}/conversations/{id}/members")
    CursorPage<GroupMemberResponse> members(
            CurrentUser me,
            @PathVariable UUID orgId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id,
            @ParameterObject @Valid CursorQuery query) {
        var page = listing.page(new OrgId(orgId), me.userId(), ConversationIds.parse(id), query);
        return new CursorPage<>(
                page.items().stream().map(GroupMemberResponse::of).toList(), page.nextCursor());
    }

    @ApiResponse(
            responseCode = "429",
            description = "RATE_LIMITED",
            headers = @Header(name = "Retry-After", schema = @Schema(type = "integer")),
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @Operation(description = """
        Adds 1 to 50 active members of this organization to the group. Every group member can add people.
        Added people can read the full history of the group, including messages from before they joined.
        Apps must warn the person before they send this request (GRP-06). People who are already in the
        group are listed in alreadyMembers and are not added again. Only the group creator can add back a
        person whom the group creator removed. Each requested ID uses one unit of the group-add limit,
        including people who are already in the group.""")
    @RequiresPermission(Permission.CHAT_USE)
    @Idempotent(replayAccess = GroupReplayAccess.class)
    @PostMapping(path = "/v1/orgs/{orgId}/conversations/{id}/members", consumes = MediaType.APPLICATION_JSON_VALUE)
    AddMembersResponse add(
            CurrentUser me,
            java.security.Principal principal,
            @PathVariable UUID orgId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id,
            @Valid @RequestBody AddMembersRequest request) {
        var conversation = ConversationIds.parse(id);
        // TRD 9.1 order 300, 9.6: after replay handling and list validation, one token per requested ID.
        var ids = validateIds("userIds", request.userIds(), null);
        limiter.consume(
                "group-add",
                RateLimiter.userSubject(principal),
                request.userIds().size());
        return AddMembersResponse.of(groups.add(new OrgId(orgId), me.userId(), conversation, ids));
    }

    @RequiresPermission(Permission.CHAT_USE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(
            responseCode = "409",
            description = "NOT_A_GROUP or CANNOT_REMOVE_SELF",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @DeleteMapping("/v1/orgs/{orgId}/conversations/{id}/members/{userId}")
    ResponseEntity<Void> remove(
            CurrentUser me,
            @PathVariable UUID orgId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String userId) {
        groups.remove(
                new OrgId(orgId),
                me.userId(),
                ConversationIds.parse(id),
                new UserId(ConversationIds.parse(userId, "userId")));
        return ResponseEntity.noContent().build();
    }

    @RequiresPermission(Permission.CHAT_USE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @NotIdempotent(reason = "A repeat after leaving gives 404 because participation has ended.")
    @ApiResponse(
            responseCode = "409",
            description = "NOT_A_GROUP",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @PostMapping("/v1/orgs/{orgId}/conversations/{id}/leave")
    ResponseEntity<Void> leave(
            CurrentUser me,
            @PathVariable UUID orgId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id) {
        groups.leave(new OrgId(orgId), me.userId(), ConversationIds.parse(id));
        return ResponseEntity.noContent().build();
    }

    @RequiresPermission(Permission.CHAT_USE)
    @ApiResponse(
            responseCode = "409",
            description = "NOT_A_GROUP",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @PatchMapping(path = "/v1/orgs/{orgId}/conversations/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ConversationResponse rename(
            CurrentUser me,
            @PathVariable UUID orgId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id,
            @Valid @RequestBody RenameGroupRequest request) {
        return ConversationResponse.of(
                groups.rename(new OrgId(orgId), me.userId(), ConversationIds.parse(id), request.name()));
    }
}
