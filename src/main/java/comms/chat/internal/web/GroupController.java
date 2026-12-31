package comms.chat.internal.web;

import comms.chat.internal.group.GroupMembers;
import comms.chat.internal.group.GroupService;
import comms.identity.CurrentUser;
import comms.identity.RequiresWorkspace;
import comms.identity.WorkspacePermission;
import comms.shared.ApiException;
import comms.shared.CursorPage;
import comms.shared.CursorQuery;
import comms.shared.FieldViolation;
import comms.shared.Idempotent;
import comms.shared.NotIdempotent;
import comms.shared.RateLimited;
import comms.shared.RateLimiter;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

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
    @Operation(
            operationId = "createGroup",
            description = "Creates a group with you as the group creator and 1 or more other active members.")
    @RequiresWorkspace(WorkspacePermission.CHAT_USE)
    @Idempotent(replayAccess = GroupReplayAccess.class)
    @RateLimited("group-create")
    @PostMapping(
            path = "/v1/workspaces/{workspaceId}/conversations/groups",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ConversationResponse> create(
            CurrentUser me, @PathVariable UUID workspaceId, @Valid @RequestBody CreateGroupRequest request) {
        var body = ConversationResponse.of(groups.create(
                new WorkspaceId(workspaceId),
                me.userId(),
                request.name(),
                validateIds("memberIds", request.memberIds(), me.userId())));
        return ResponseEntity.created(URI.create("/v1/workspaces/" + workspaceId + "/conversations/" + body.id()))
                .body(body);
    }

    @RequiresWorkspace(WorkspacePermission.CHAT_USE)
    @ApiResponse(
            responseCode = "409",
            description = "NOT_A_GROUP",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @ApiResponse(responseCode = "200", description = "Success.", useReturnTypeSchema = true)
    @Operation(operationId = "listGroupMembers")
    @GetMapping("/v1/workspaces/{workspaceId}/conversations/{id}/members")
    CursorPage<GroupMemberResponse> members(
            CurrentUser me,
            @PathVariable UUID workspaceId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id,
            @ParameterObject @Valid CursorQuery query) {
        var page = listing.page(new WorkspaceId(workspaceId), me.userId(), ConversationIds.parse(id), query);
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
    @Operation(operationId = "addGroupMembers", description = """
        Adds 1 to 50 active members of this workspace to the group. Every group member can add people.
        Added people can read the full history of the group, including messages from before they joined.
        Apps must warn the person before they send this request (GRP-06). People who are already in the
        group are listed in alreadyMembers and are not added again. Only the group creator can add back a
        person whom the group creator removed. Each requested ID uses one unit of the group-add limit,
        including people who are already in the group.""")
    @RequiresWorkspace(WorkspacePermission.CHAT_USE)
    @Idempotent(replayAccess = GroupReplayAccess.class)
    @ApiResponse(responseCode = "200", description = "Success.", useReturnTypeSchema = true)
    @PostMapping(
            path = "/v1/workspaces/{workspaceId}/conversations/{id}/members",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    AddMembersResponse add(
            CurrentUser me,
            java.security.Principal principal,
            @PathVariable UUID workspaceId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id,
            @Valid @RequestBody AddMembersRequest request) {
        var conversation = ConversationIds.parse(id);
        // TRD 9.1 order 300, 9.6: after replay handling and list validation, one token per requested ID.
        var ids = validateIds("userIds", request.userIds(), null);
        limiter.consume(
                "group-add",
                RateLimiter.userSubject(principal),
                request.userIds().size());
        return AddMembersResponse.of(groups.add(new WorkspaceId(workspaceId), me.userId(), conversation, ids));
    }

    @RequiresWorkspace(WorkspacePermission.CHAT_USE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(
            responseCode = "409",
            description = "NOT_A_GROUP or CANNOT_REMOVE_SELF",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @Operation(operationId = "removeGroupMember")
    @DeleteMapping("/v1/workspaces/{workspaceId}/conversations/{id}/members/{userId}")
    ResponseEntity<Void> remove(
            CurrentUser me,
            @PathVariable UUID workspaceId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String userId) {
        groups.remove(
                new WorkspaceId(workspaceId),
                me.userId(),
                ConversationIds.parse(id),
                new UserId(ConversationIds.parse(userId, "userId")));
        return ResponseEntity.noContent().build();
    }

    @RequiresWorkspace(WorkspacePermission.CHAT_USE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @NotIdempotent(reason = "A repeat after leaving gives 404 because participation has ended.")
    @ApiResponse(
            responseCode = "409",
            description = "NOT_A_GROUP",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @Operation(operationId = "leaveGroup")
    @PostMapping("/v1/workspaces/{workspaceId}/conversations/{id}/leave")
    ResponseEntity<Void> leave(
            CurrentUser me,
            @PathVariable UUID workspaceId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id) {
        groups.leave(new WorkspaceId(workspaceId), me.userId(), ConversationIds.parse(id));
        return ResponseEntity.noContent().build();
    }

    @RequiresWorkspace(WorkspacePermission.CHAT_USE)
    @ApiResponse(
            responseCode = "409",
            description = "NOT_A_GROUP",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @ApiResponse(responseCode = "200", description = "Success.", useReturnTypeSchema = true)
    @Operation(operationId = "renameGroup")
    @PatchMapping(path = "/v1/workspaces/{workspaceId}/conversations/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ConversationResponse rename(
            CurrentUser me,
            @PathVariable UUID workspaceId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id,
            @Valid @RequestBody RenameGroupRequest request) {
        return ConversationResponse.of(
                groups.rename(new WorkspaceId(workspaceId), me.userId(), ConversationIds.parse(id), request.name()));
    }
}
