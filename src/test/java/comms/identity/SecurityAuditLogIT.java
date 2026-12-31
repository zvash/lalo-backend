package comms.identity;

import static comms.identity.spi.MembershipStatus.*;
import static comms.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.*;

import comms.shared.*;
import fixture.db.OwnerJdbc;
import fixture.identity.*;
import fixture.organizations.MembershipRows;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

@AccessWebTest
class SecurityAuditLogIT {
    @Autowired
    SecurityAuditLog log;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    PostgreSQLContainer db;

    @Autowired
    MembershipRows memberships;

    final OrgId org = new OrgId(UUID.randomUUID());
    final UserId actor = new UserId(UUID.randomUUID());

    AuditEntry entry() {
        return new AuditEntry(AuditAction.MEMBER_LEFT, org, actor, AuditTargetType.USER, actor.value(), Map.of());
    }

    void businessWrite() {
        jdbc.sql("""
insert into org.user_profile(user_id,email,full_name,time_zone,locale)
values (?,?,'Ana','UTC','en')
""").params(actor.value(), actor.value() + "@example.test").update();
        log.append(entry());
    }

    void counts(int expected) {
        assertThat(jdbc.sql("select count(*) from iam.security_audit_log where org_id=?")
                        .param(org.value())
                        .query(Integer.class)
                        .single())
                .isEqualTo(expected);
        assertThat(jdbc.sql("select count(*) from org.user_profile where user_id=?")
                        .param(actor.value())
                        .query(Integer.class)
                        .single())
                .isEqualTo(expected);
    }

    @Test
    void atomicAndMandatory() {
        assertThatThrownBy(() -> log.append(entry())).isInstanceOf(IllegalTransactionStateException.class);
        tx.executeWithoutResult(status -> {
            businessWrite();
            counts(1);
            status.setRollbackOnly();
        });
        counts(0);
        tx.executeWithoutResult(status -> {
            businessWrite();
            assertThat(jdbc.sql(
                                    "select occurred_at=now() and uuid_extract_version(id)=7 from iam.security_audit_log where org_id=?")
                            .param(org.value())
                            .query(Boolean.class)
                            .single())
                    .isTrue();
        });
        counts(1);
    }

    @Test
    void missingPartitionRollsBack() {
        var owner = new OwnerJdbc(db).client();
        var table = OwnerJdbc.month(owner, 0);
        var bounds = owner.sql("select pg_get_expr(relpartbound,oid) from pg_class where oid=?::regclass")
                .param(table)
                .query(String.class)
                .single();
        owner.sql("alter table iam.security_audit_log detach partition " + table)
                .update();
        try {
            assertThatThrownBy(() -> tx.executeWithoutResult(s -> businessWrite()))
                    .isInstanceOf(DataIntegrityViolationException.class);
            counts(0);
        } finally {
            owner.sql("alter table iam.security_audit_log attach partition " + table + " " + bounds)
                    .update();
        }
    }

    @Test
    void probe(@LocalServerPort int port) {
        var r = new AccessRequests(port);
        memberships.put(r.org, r.user, OWNER, ACTIVE);
        assertThat(r.post(r.base + "/audit", UUID.randomUUID()).getStatusCode().value())
                .isEqualTo(204);
        assertThat(jdbc.sql(
                                "select actor_user_id=target_id and details=jsonb_build_object('workspaceIds',jsonb_build_array()) and source_event_id is null from iam.security_audit_log where org_id=?")
                        .param(r.org.value())
                        .query(Boolean.class)
                        .single())
                .isTrue();
    }

    @Test
    void strictDetails() {
        var id = UUID.randomUUID();
        var values = new HashMap<>(Map.of("role", "MEMBER", "invitationId", id.toString()));
        var entry = invitation(id, values);
        values.clear();
        assertThat(entry.details()).hasSize(2);
        assertThatThrownBy(() -> entry.details().clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThat(entry.toString()).doesNotContain(id.toString(), "MEMBER");
        for (int i = 0; i < 17; i++) values.put("key" + i, "ADMIN");
        for (var invalid : List.of(
                values,
                Map.of("role", "test@example.org"),
                Map.of("role", "ADMIN", "invitationId", "1-2-3-4-5"),
                Map.of("role", "a".repeat(201)),
                Map.of("role", "OWNER"),
                Map.of("role", "ADMIN", "text", "hello"),
                Map.of("bad_key", "ADMIN"),
                Map.of("role", "free text"))) {
            assertThatThrownBy(() -> invitation(id, invalid)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> new AuditEntry(AuditAction.SIGN_IN, org, actor, null, null, Map.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AuditEntry(AuditAction.MEMBER_LEFT, org, null, AuditTargetType.USER, id, Map.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() ->
                        new AuditEntry(AuditAction.MEMBER_REMOVED, org, actor, AuditTargetType.USER, null, Map.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    AuditEntry invitation(UUID id, Map<String, String> values) {
        return new AuditEntry(AuditAction.INVITATION_CREATED, org, actor, AuditTargetType.INVITATION, id, values);
    }
}
