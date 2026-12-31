package comms.identity.internal.store;

import comms.identity.AuditEntry;
import comms.identity.internal.audit.AuditPosition;
import comms.identity.internal.audit.AuditView;
import comms.shared.NotTenantScoped;
import comms.shared.OrgId;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class SecurityAuditLogRepository {
    private final JdbcClient jdbc;
    private final JsonMapper json;

    SecurityAuditLogRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    private static java.util.Map<String, ?> details(AuditEntry entry) {
        if (entry.workspaceId() != null
                || (entry.action() != comms.identity.AuditAction.MEMBER_LEFT
                        && entry.action() != comms.identity.AuditAction.MEMBER_REMOVED)) return entry.details();
        var result = new java.util.HashMap<String, Object>(entry.details());
        result.put(
                "workspaceIds",
                entry.exitedWorkspaces().stream()
                        .map(comms.shared.WorkspaceId::value)
                        .toList());
        return result;
    }

    @NotTenantScoped(reason = "Account actions have no organization.")
    public void insert(UUID id, AuditEntry entry) {
        jdbc.sql("""
                insert into iam.security_audit_log(id,actor_user_id,org_id,workspace_id,action,target_type,target_id,details)
                values(?,?,?,?,?,?,?,cast(? as jsonb))
                """)
                .params(
                        id,
                        entry.actorUserId() == null ? null : entry.actorUserId().value(),
                        entry.orgId() == null ? null : entry.orgId().value(),
                        entry.workspaceId() == null ? null : entry.workspaceId().value(),
                        entry.action().name(),
                        entry.targetType() == null ? null : entry.targetType().name(),
                        entry.targetId(),
                        json.writeValueAsString(details(entry)))
                .update();
    }

    @NotTenantScoped(reason = "Keycloak account events are global.")
    public void insertImported(UUID id, AuditEntry entry, Instant occurredAt, String sourceId) {
        jdbc.sql("""
                insert into iam.security_audit_log(id,actor_user_id,action,target_type,target_id,details,occurred_at,source_event_id)
                values(?,?,?,?,?,cast(? as jsonb),?,?)
                on conflict(source_event_id,occurred_at) where source_event_id is not null do nothing
                """)
                .params(
                        id,
                        entry.actorUserId() == null ? null : entry.actorUserId().value(),
                        entry.action().name(),
                        entry.targetType() == null ? null : entry.targetType().name(),
                        entry.targetId(),
                        json.writeValueAsString(entry.details()),
                        occurredAt.atOffset(ZoneOffset.UTC),
                        sourceId)
                .update();
    }

    public List<AuditView> page(OrgId orgId, @Nullable AuditPosition after, int limitPlusOne) {
        return jdbc.sql("""
                select id, occurred_at, actor_user_id, action, target_type, target_id,
                case when details->'workspaceIds' is not null then
                    jsonb_set(details,'{workspaceIds}',to_jsonb((details->'workspaceIds')::text))
                else details end as details
                from iam.security_audit_log
                where org_id = :orgId
                  and occurred_at >= (((now() at time zone 'UTC') - interval '1 year') at time zone 'UTC')
                  and (cast(:afterTime as timestamptz) is null
                       or (occurred_at, id) < (cast(:afterTime as timestamptz), cast(:afterId as uuid)))
                order by occurred_at desc, id desc
                limit :limit
                """)
                .param("orgId", orgId.value())
                .param("afterTime", after == null ? null : after.occurredAt().atOffset(ZoneOffset.UTC))
                .param("afterId", after == null ? null : after.id())
                .param("limit", limitPlusOne)
                .query((rs, row) -> new AuditView(
                        rs.getObject("id", UUID.class),
                        rs.getTimestamp("occurred_at").toInstant(),
                        rs.getString("action"),
                        rs.getObject("actor_user_id", UUID.class),
                        rs.getString("target_type"),
                        rs.getObject("target_id", UUID.class),
                        json.readValue(rs.getString("details"), new TypeReference<Map<String, String>>() {})))
                .list();
    }
}
