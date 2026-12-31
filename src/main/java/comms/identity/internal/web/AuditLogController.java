package comms.identity.internal.web;

import comms.identity.OrgPermission;
import comms.identity.RequiresOrg;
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
            operationId = "listAuditEntries",
            summary = "Read the organization security audit log",
            description = "Returns the last year of organization activity, newest first. Use nextCursor to continue.")
    @RequiresOrg(OrgPermission.AUDIT_READ)
    @GetMapping("/v1/orgs/{orgId}/audit-log")
    CursorPage<AuditEntryResponse> list(@PathVariable UUID orgId, @ParameterObject @Valid CursorQuery query) {
        return reader.page(new OrgId(orgId), query, AuditEntryResponse::from);
    }
}
