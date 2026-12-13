package fixture.web;

import com.lalo.shared.ApiException;
import com.lalo.shared.CodePointLength;
import com.lalo.shared.CommonErrorCode;
import com.lalo.shared.CursorCodec;
import com.lalo.shared.CursorPage;
import com.lalo.shared.CursorQuery;
import com.lalo.shared.Idempotent;
import com.lalo.shared.NotIdempotent;
import com.lalo.shared.RateLimited;
import com.lalo.shared.RateLimiter;
import com.lalo.shared.Text;
import com.lalo.shared.Visibility;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.security.Principal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ProbeController {
    private static final int ITEM_COUNT = 230;
    private final CursorCodec cursors;

    private final ProbeGroups groups;
    private final RateLimiter limiter;

    ProbeController(CursorCodec cursors, ProbeGroups groups, RateLimiter limiter) {
        this.groups = groups;
        this.cursors = cursors;
        this.limiter = limiter;
    }

    @RateLimited("probe")
    @GetMapping("/v1/probe/limited")
    void limited() {}

    @RateLimited("invitation-preview")
    @GetMapping("/v1/probe/limited-ip")
    void limitedByIp() {}

    @Idempotent(replayAccess = ProbeGroups.class)
    @RateLimited("probe")
    @PostMapping("/v1/probe/limited")
    ResponseEntity<GroupResponse> limitedCreate(@Valid @RequestBody GroupRequest request, Principal caller) {
        return createGroup(request, caller);
    }

    record ItemResponse(int id) {}

    private record ItemPosition(int version, String sort, int id) {
        ItemPosition {
            if (version != 1 || !"idAsc".equals(sort) || id < 1 || id > ITEM_COUNT) {
                throw new IllegalArgumentException("Invalid item position");
            }
        }
    }

    @GetMapping("/v1/probe/items")
    CursorPage<ItemResponse> items(@ParameterObject @Valid CursorQuery query) {
        int after = query.cursor() == null
                ? 0
                : cursors.decode(query.cursor(), ItemPosition.class).id();
        int limit = query.limitOrDefault();
        var rows = IntStream.rangeClosed(after + 1, ITEM_COUNT)
                .limit(limit + 1)
                .boxed()
                .toList();
        return CursorPage.fromLookahead(
                rows, limit, id -> new ItemPosition(1, "idAsc", id), ItemResponse::new, cursors);
    }

    record EchoResponse(int bytes) {}

    @NotIdempotent(reason = "This probe only counts bytes.")
    @PostMapping("/v1/probe/echo")
    EchoResponse echo(@RequestBody byte[] body) {
        return new EchoResponse(body.length);
    }

    record GroupRequest(
            @NotBlank @CodePointLength(max = 80) @Pattern(regexp = Text.SINGLE_LINE_PATTERN)
            String name,

            @NotNull @Size(min = 1, max = 99) List<@NotNull UUID> memberIds) {
        GroupRequest {
            name = Text.singleLine(name);
        }

        @Override
        public String toString() {
            return "GroupRequest[redacted]";
        }
    }

    record GroupResponse(UUID id, String name, Instant createdAt) {
        @Override
        public String toString() {
            return "GroupResponse[id=" + id + "]";
        }
    }

    record MessageRequest(String text) {
        @Override
        public String toString() {
            return "MessageRequest[redacted]";
        }
    }

    @NotIdempotent(reason = "This probe only checks JSON parsing.")
    @PostMapping("/v1/probe/messages")
    void message(@RequestBody MessageRequest request) {}

    @Idempotent(replayAccess = ProbeGroups.class)
    @PostMapping("/v1/probe/groups")
    ResponseEntity<GroupResponse> createGroup(@Valid @RequestBody GroupRequest request, Principal caller) {
        var id = groups.create(caller.getName());
        return ResponseEntity.created(URI.create("/v1/probe/groups/" + id))
                .header("Set-Cookie", "probe=one-time")
                .header("Authorization", "private")
                .header("X-Trace-Id", "original")
                .body(new GroupResponse(id, request.name(), Instant.parse("2026-12-08T09:30:00Z")));
    }

    @Idempotent(replayAccess = ProbeGroups.class)
    @PostMapping("/v1/probe/groups/{id}/members")
    ConversationResponse addMembers(
            @PathVariable UUID id,
            @RequestBody @Size(min = 1, max = 50) List<@NotNull UUID> members,
            Principal caller) {
        if (members.stream().distinct().count() != members.size()) {
            throw new ApiException(CommonErrorCode.VALIDATION_FAILED);
        }
        limiter.consume("group-add", RateLimiter.userSubject(caller), members.size());
        groups.add(id, caller.getName());
        return new ConversationResponse(id);
    }

    record ConversationResponse(UUID id) {}

    @GetMapping(value = "/v1/probe/conversations/{id}", produces = "application/json")
    ConversationResponse conversation(@PathVariable UUID id, JwtAuthenticationToken caller) {
        return conversation(ProbeConversations.ORG, id, caller);
    }

    @GetMapping("/v1/probe/orgs/{orgId}/conversations/{id}")
    ConversationResponse conversation(@PathVariable UUID orgId, @PathVariable UUID id, JwtAuthenticationToken caller) {
        // The in-memory membership fixtures are keyed by token subject.
        var user = caller.getToken().getSubject();
        ProbeConversations.requireMembership(orgId, user);
        var visible = ProbeConversations.findForParticipant(orgId, id, user);
        return new ConversationResponse(Visibility.orNotFound(visible, ProbeErrorCode.CONVERSATION_NOT_FOUND));
    }

    @NotIdempotent(reason = "This probe always returns a domain error.")
    @PostMapping("/v1/probe/members")
    void members(@RequestBody List<UUID> userIds) {
        throw new ApiException(ProbeErrorCode.NOT_ACTIVE_MEMBERS, null, Map.of("userIds", userIds), null);
    }

    @GetMapping("/v1/probe/parameters")
    void parameters(@RequestParam("limit") @Min(1) int count, @RequestHeader("X-Page") @Min(1) int page) {}

    @GetMapping("/v1/probe/fail")
    void fail(@RequestHeader(value = "X-Probe-Failure", required = false) String privateData) {
        throw new IllegalStateException(
                "private exception message " + privateData,
                new IllegalArgumentException("private cause " + privateData));
    }

    @GetMapping("/v1/probe/forbidden")
    void forbidden() {
        throw new AccessDeniedException("private denial reason");
    }

    @GetMapping("/v1/probe/retry")
    void retry() {
        throw ApiException.rateLimited(Duration.ofMillis(1200));
    }

    @GetMapping({"/v1/invitations/{token}", "/v1/probe/invitations/{token}"})
    void previewInvitation() {
        throw new ApiException(CommonErrorCode.NOT_FOUND);
    }

    @NotIdempotent(reason = "This probe only tests path privacy.")
    @PostMapping("/v1/invitations/{token}/accept")
    void acceptInvitation() {
        throw new ApiException(CommonErrorCode.NOT_FOUND);
    }
}
