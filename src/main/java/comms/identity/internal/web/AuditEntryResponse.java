package comms.identity.internal.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import comms.identity.internal.audit.AuditView;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@JsonInclude(JsonInclude.Include.ALWAYS)
@io.swagger.v3.oas.annotations.media.Schema(
        requiredProperties = {"action", "actorUserId", "details", "id", "occurredAt", "targetId", "targetType"})
record AuditEntryResponse(
        UUID id,
        Instant occurredAt,

        @Schema(
                pattern = "^[A-Z][A-Z0-9_]{0,63}$",
                description =
                        "Known actions include ORGANIZATION_CREATED, ORGANIZATION_SLUG_CHANGED, MEMBER_ROLE_CHANGED, MEMBER_LEFT, MEMBER_USERNAME_CHANGED, MEMBER_REMOVED, INVITATION_CREATED, INVITATION_RESENT, INVITATION_REVOKED and INVITATION_ACCEPTED. Accept new values.")
        String action,

        @Schema(
                types = {"string", "null"},
                format = "uuid")
        @Nullable
        UUID actorUserId,

        @Schema(
                types = {"string", "null"},
                pattern = "^[A-Z][A-Z0-9_]{0,31}$",
                description = "Known targets include USER, INVITATION and ORGANIZATION. Accept new values.")
        @Nullable
        String targetType,

        @Schema(
                types = {"string", "null"},
                format = "uuid")
        @Nullable
        UUID targetId,

        Map<String, String> details) {
    static AuditEntryResponse from(AuditView row) {
        return new AuditEntryResponse(
                row.id(),
                row.occurredAt(),
                row.action(),
                row.actorUserId(),
                row.targetType(),
                row.targetId(),
                row.details());
    }

    @Override
    public String toString() {
        return "AuditEntryResponse[id=" + id + "]";
    }
}
