package comms.identity.internal.web;

import comms.identity.Permission;
import comms.identity.RequiresPermission;
import comms.identity.internal.audit.AuditLogReader;
import comms.shared.*;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.*;

@RestController
class AuditLogController {
    private final AuditLogReader reader;

    AuditLogController(AuditLogReader reader) {
        this.reader = reader;
    }

    @Operation(
            summary = "Read the organization security audit log",
            description = "Returns the last year of organization activity, newest first. Use nextCursor to continue.")
    @RequiresPermission(Permission.AUDIT_READ)
    @GetMapping("/v1/orgs/{orgId}/audit-log")
    CursorPage<AuditEntryResponse> list(@PathVariable UUID orgId, @ParameterObject @Valid CursorQuery query) {
        return reader.page(new OrgId(orgId), query, AuditEntryResponse::from);
    }
}
