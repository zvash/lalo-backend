package fixture.identity;

import comms.identity.*;
import comms.identity.RequiresOrg;
import comms.shared.*;
import java.net.URI;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
public class AccessProbeController {
    private final AccessProbeThings things;

    private final SecurityAuditLog audit;

    AccessProbeController(AccessProbeThings things, SecurityAuditLog audit) {
        this.audit = audit;
        this.things = things;
    }

    @PostMapping("/v1/orgs/{orgId}/probe/audit")
    @NotIdempotent(reason = "Each probe records a new action.")
    @RequiresOrg(OrgPermission.ORG_READ)
    @Transactional
    public ResponseEntity<Void> audit(@PathVariable UUID orgId, CurrentUser user) {
        audit.append(new AuditEntry(
                AuditAction.MEMBER_LEFT,
                new OrgId(orgId),
                user.userId(),
                AuditTargetType.USER,
                user.userId().value(),
                Map.of()));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/v1/workspaces/{workspaceId}/probe/permissions/WORKSPACE_READ")
    @RequiresWorkspace(WorkspacePermission.WORKSPACE_READ)
    ResponseEntity<Void> workspaceRead() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/v1/orgs/{orgId}/probe/permissions/ORG_READ")
    @RequiresOrg(OrgPermission.ORG_READ)
    ResponseEntity<Void> orgRead() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/v1/orgs/{orgId}/probe/permissions/ORG_UPDATE")
    @RequiresOrg(OrgPermission.ORG_UPDATE)
    ResponseEntity<Void> orgUpdate() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/v1/orgs/{orgId}/probe/permissions/ORG_UPDATE_SLUG")
    @RequiresOrg(OrgPermission.ORG_UPDATE_SLUG)
    ResponseEntity<Void> orgUpdateSlug() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/v1/orgs/{orgId}/probe/permissions/ORG_DELETE")
    @RequiresOrg(OrgPermission.ORG_DELETE)
    ResponseEntity<Void> orgDelete() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/v1/orgs/{orgId}/probe/permissions/MEMBER_INVITE")
    @RequiresOrg(OrgPermission.MEMBER_INVITE)
    ResponseEntity<Void> memberInvite() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/v1/orgs/{orgId}/probe/permissions/ADMIN_INVITE")
    @RequiresOrg(OrgPermission.ADMIN_INVITE)
    ResponseEntity<Void> adminInvite() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/v1/orgs/{orgId}/probe/permissions/INVITATION_MANAGE")
    @RequiresOrg(OrgPermission.INVITATION_MANAGE)
    ResponseEntity<Void> invitationManage() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/v1/orgs/{orgId}/probe/permissions/MEMBER_ADD_DIRECT")
    @RequiresOrg(OrgPermission.MEMBER_ADD_DIRECT)
    ResponseEntity<Void> memberAddDirect() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/v1/workspaces/{workspaceId}/probe/permissions/MEMBER_DETAILS_READ")
    @RequiresWorkspace(WorkspacePermission.MEMBER_DETAILS_READ)
    ResponseEntity<Void> memberDetailsRead() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/v1/workspaces/{workspaceId}/probe/permissions/ROLE_CHANGE")
    @RequiresWorkspace(WorkspacePermission.ROLE_CHANGE)
    ResponseEntity<Void> roleChange() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/v1/workspaces/{workspaceId}/probe/permissions/MEMBER_REMOVE")
    @RequiresWorkspace(WorkspacePermission.MEMBER_REMOVE)
    ResponseEntity<Void> memberRemove() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/v1/workspaces/{workspaceId}/probe/permissions/ADMIN_REMOVE")
    @RequiresWorkspace(WorkspacePermission.ADMIN_REMOVE)
    ResponseEntity<Void> adminRemove() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/v1/workspaces/{workspaceId}/probe/permissions/WORKSPACE_LEAVE")
    @RequiresWorkspace(WorkspacePermission.WORKSPACE_LEAVE)
    ResponseEntity<Void> orgLeave() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/v1/orgs/{orgId}/probe/permissions/AUDIT_READ")
    @RequiresOrg(OrgPermission.AUDIT_READ)
    ResponseEntity<Void> auditRead() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/v1/workspaces/{workspaceId}/probe/permissions/CHAT_USE")
    @RequiresWorkspace(WorkspacePermission.CHAT_USE)
    ResponseEntity<Void> chatUse() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/v1/workspaces/{workspaceId}/probe/permissions/SEARCH_USE")
    @RequiresWorkspace(WorkspacePermission.SEARCH_USE)
    ResponseEntity<Void> searchUse() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/v1/orgs/{orgId}/probe/things/{thingId}")
    @RequiresOrg(OrgPermission.ORG_READ)
    UUID thing(@PathVariable UUID orgId, @PathVariable UUID thingId) {
        return Visibility.orNotFound(things.find(orgId, thingId), AccessProbeErrorCode.THING_NOT_FOUND);
    }

    @PostMapping("/v1/orgs/{orgId}/probe/things")
    @RequiresOrg(OrgPermission.ORG_READ)
    @RateLimited("probe")
    @Idempotent(replayAccess = AccessProbeThings.class)
    ResponseEntity<Void> create(@PathVariable UUID orgId) {
        return ResponseEntity.created(URI.create("/v1/orgs/" + orgId + "/probe/things/" + things.create(orgId)))
                .build();
    }

    @PostMapping("/v1/orgs/{orgId}/probe/restricted-things")
    @RequiresOrg(OrgPermission.AUDIT_READ)
    @RateLimited("probe")
    @Idempotent(replayAccess = AccessProbeThings.class)
    ResponseEntity<Void> restricted(@PathVariable UUID orgId) {
        return ResponseEntity.created(URI.create("/v1/orgs/" + orgId + "/probe/things/" + things.create(orgId)))
                .build();
    }

    @GetMapping("/v1/workspaces/{workspaceId}/probe/permissions/OWN_NAMES_UPDATE")
    @RequiresWorkspace(WorkspacePermission.OWN_NAMES_UPDATE)
    ResponseEntity<Void> names() {
        return ResponseEntity.noContent().build();
    }
}
