package fixture.identity;

import com.lalo.identity.*;
import com.lalo.identity.RequiresPermission;
import com.lalo.shared.*;
import java.net.URI;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/v1/orgs/{orgId}/probe")
public class AccessProbeController {
    private final AccessProbeThings things;

    private final SecurityAuditLog audit;

    AccessProbeController(AccessProbeThings things, SecurityAuditLog audit) {
        this.audit = audit;
        this.things = things;
    }

    @PostMapping("/audit")
    @NotIdempotent(reason = "Each probe records a new action.")
    @RequiresPermission(Permission.ORG_READ)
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

    @GetMapping("/permissions/ORG_READ")
    @RequiresPermission(Permission.ORG_READ)
    ResponseEntity<Void> orgRead() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/permissions/ORG_UPDATE")
    @RequiresPermission(Permission.ORG_UPDATE)
    ResponseEntity<Void> orgUpdate() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/permissions/ORG_UPDATE_SLUG")
    @RequiresPermission(Permission.ORG_UPDATE_SLUG)
    ResponseEntity<Void> orgUpdateSlug() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/permissions/ORG_DELETE")
    @RequiresPermission(Permission.ORG_DELETE)
    ResponseEntity<Void> orgDelete() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/permissions/MEMBER_INVITE")
    @RequiresPermission(Permission.MEMBER_INVITE)
    ResponseEntity<Void> memberInvite() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/permissions/ADMIN_INVITE")
    @RequiresPermission(Permission.ADMIN_INVITE)
    ResponseEntity<Void> adminInvite() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/permissions/INVITATION_MANAGE")
    @RequiresPermission(Permission.INVITATION_MANAGE)
    ResponseEntity<Void> invitationManage() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/permissions/MEMBER_ADD_DIRECT")
    @RequiresPermission(Permission.MEMBER_ADD_DIRECT)
    ResponseEntity<Void> memberAddDirect() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/permissions/MEMBER_DETAILS_READ")
    @RequiresPermission(Permission.MEMBER_DETAILS_READ)
    ResponseEntity<Void> memberDetailsRead() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/permissions/ROLE_CHANGE")
    @RequiresPermission(Permission.ROLE_CHANGE)
    ResponseEntity<Void> roleChange() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/permissions/MEMBER_REMOVE")
    @RequiresPermission(Permission.MEMBER_REMOVE)
    ResponseEntity<Void> memberRemove() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/permissions/ADMIN_REMOVE")
    @RequiresPermission(Permission.ADMIN_REMOVE)
    ResponseEntity<Void> adminRemove() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/permissions/ORG_LEAVE")
    @RequiresPermission(Permission.ORG_LEAVE)
    ResponseEntity<Void> orgLeave() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/permissions/AUDIT_READ")
    @RequiresPermission(Permission.AUDIT_READ)
    ResponseEntity<Void> auditRead() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/permissions/CHAT_USE")
    @RequiresPermission(Permission.CHAT_USE)
    ResponseEntity<Void> chatUse() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/permissions/SEARCH_USE")
    @RequiresPermission(Permission.SEARCH_USE)
    ResponseEntity<Void> searchUse() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/things/{thingId}")
    @RequiresPermission(Permission.ORG_READ)
    UUID thing(@PathVariable UUID orgId, @PathVariable UUID thingId) {
        return Visibility.orNotFound(things.find(orgId, thingId), AccessProbeErrorCode.THING_NOT_FOUND);
    }

    @PostMapping("/things")
    @RequiresPermission(Permission.CHAT_USE)
    @RateLimited("probe")
    @Idempotent(replayAccess = AccessProbeThings.class)
    ResponseEntity<Void> create(@PathVariable UUID orgId) {
        return ResponseEntity.created(URI.create("/v1/orgs/" + orgId + "/probe/things/" + things.create(orgId)))
                .build();
    }

    @PostMapping("/restricted-things")
    @RequiresPermission(Permission.AUDIT_READ)
    @RateLimited("probe")
    @Idempotent(replayAccess = AccessProbeThings.class)
    ResponseEntity<Void> restricted(@PathVariable UUID orgId) {
        return ResponseEntity.created(URI.create("/v1/orgs/" + orgId + "/probe/things/" + things.create(orgId)))
                .build();
    }

    @GetMapping("/permissions/OWN_NAMES_UPDATE")
    @RequiresPermission(Permission.OWN_NAMES_UPDATE)
    ResponseEntity<Void> names() {
        return ResponseEntity.noContent().build();
    }
}
