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

    GroupController(GroupService groups, GroupMembers listing) {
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
}
