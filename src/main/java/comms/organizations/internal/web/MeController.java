package comms.organizations.internal.web;

import comms.identity.CurrentUser;
import comms.organizations.internal.membership.MemberQueries;
import comms.organizations.internal.profile.ProfileService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping(value = "/v1/me", produces = MediaType.APPLICATION_JSON_VALUE)
class MeController {
    private final ProfileService profiles;

    private final MemberQueries members;

    MeController(ProfileService profiles, MemberQueries members) {
        this.members = members;
        this.profiles = profiles;
    }

    @Operation(operationId = "getMe")
    @GetMapping
    MeResponse get(CurrentUser me) {
        return MeResponse.of(profiles.require(me.userId()), members.all(me.userId()));
    }

    @Operation(operationId = "listMyWorkspaces")
    @GetMapping("/workspaces")
    java.util.List<MyWorkspaceResponse> workspaces(CurrentUser me) {
        var profile = profiles.require(me.userId());
        return members.all(me.userId()).stream()
                .map(m -> new MyWorkspaceResponse(
                        m.id(),
                        m.id(),
                        m.name(),
                        m.name(),
                        m.slug(),
                        m.role(),
                        m.role(),
                        m.username(),
                        profile.fullName(),
                        m.nickname()))
                .sorted(java.util.Comparator.comparing(
                                MyWorkspaceResponse::organizationName, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(MyWorkspaceResponse::name, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(row -> row.workspaceId().toString()))
                .toList();
    }

    @Operation(operationId = "updateMe")
    @PatchMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    MeResponse update(CurrentUser me, @Valid @RequestBody UpdateMeRequest request) {
        return MeResponse.of(profiles.update(me.userId(), request.changes()), members.all(me.userId()));
    }
}
