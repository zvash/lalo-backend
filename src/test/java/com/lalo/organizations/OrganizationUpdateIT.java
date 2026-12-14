package com.lalo.organizations;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static fixture.organizations.OrgRequests.*;
import static org.assertj.core.api.Assertions.*;

import com.lalo.identity.*;
import com.lalo.identity.spi.*;
import com.lalo.shared.*;
import fixture.db.*;
import fixture.identity.*;
import fixture.organizations.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.testcontainers.postgresql.PostgreSQLContainer;

@AccessWebTest
class OrganizationUpdateIT {
    @Autowired
    MembershipRows rows;

    @LocalServerPort
    int port;

    OrgRequests r;

    @BeforeEach
    void setup() {
        r = new OrgRequests(port);
    }

    @Autowired
    PostgreSQLContainer db;

    @Test
    void updates() {
        rows.put(r.org, r.user, OWNER, ACTIVE);
        String current = expect(r.get(r.path), 200).get("slug").asString();
        var before = updated();
        var ignored = new HashMap<String, String>();
        ignored.put("description", null);
        ignored.put("unknown", "x");
        expect(r.patch(r.path, ignored), 200);
        expect(r.patch(r.path, Map.of()), 200);
        assertThat(updated()).isEqualTo(before);
        expect(r.patch(r.path, Map.of("name", "First", "description", "First")), 200);
        var other = new OrgRequests(port);
        rows.put(r.org, other.user, ADMIN, ACTIVE);
        error(other.patch(r.path, Map.of("slug", slug(), "name", "Blocked")), 403, "FORBIDDEN");
        assertThat(expect(r.get(r.path), 200).get("name").asString()).isEqualTo("First");
        var body = expect(
                other.patch(
                        r.path,
                        Map.of("slug", current.toUpperCase(Locale.ROOT), "name", " Next ", "description", " New ")),
                200);
        assertThat(body.get("name").asString()).isEqualTo("Next");
        assertThat(body.get("description").asString()).isEqualTo(" New ");
        assertThat(expect(r.patch(r.path, Map.of("description", "")), 200)
                        .get("description")
                        .isNull())
                .isTrue();
        for (var field : List.of("slug", "name")) error(r.patch(r.path, Map.of(field, " ")), 400, "VALIDATION_FAILED");
        var next = slug();
        expect(r.patch(r.path, Map.of("slug", next)), 200);
        expect(r.create(current, UUID.randomUUID()), 201);
        error(r.patch(r.path, Map.of("slug", current)), 409, "SLUG_TAKEN");
        var audit = expect(r.get(r.path + "/audit-log"), 200).get("items");
        assertThat(audit).hasSize(1);
        assertThat(audit.get(0).get("action").asString()).isEqualTo("ORGANIZATION_SLUG_CHANGED");
        assertThat(audit.toString()).doesNotContain(next, current);
    }

    java.time.Instant updated() {
        return rows.jdbc()
                .sql("select updated_at from org.organization where id=?")
                .param(r.org.value())
                .query(java.time.Instant.class)
                .single();
    }

    @Test
    void rechecksAfterWaiting() throws Exception {
        rows.put(r.org, r.user, ADMIN, ACTIVE);
        try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            java.util.concurrent.Future<org.springframework.http.ResponseEntity<String>> result;
            try (var lock = new OrgLock(db, r.org)) {
                lock.demote(r.org, r.user);
                result = pool.submit(() -> r.patch(r.path, Map.of("name", "Denied")));
                org.awaitility.Awaitility.await().until(() -> LockWaits.count(db) == 1);
            }
            error(result.get(), 403, "FORBIDDEN");
            error(r.patch(r.path, Map.of("name", "Denied")), 403, "FORBIDDEN");
        }
    }

    @Test
    void auditValidation() {
        for (var action : List.of(AuditAction.ORGANIZATION_CREATED, AuditAction.ORGANIZATION_SLUG_CHANGED)) {
            assertThatIllegalArgumentException()
                    .isThrownBy(() ->
                            new AuditEntry(action, r.org, null, AuditTargetType.ORGANIZATION, r.org.value(), Map.of()));
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> new AuditEntry(
                            action, r.org, r.user, AuditTargetType.ORGANIZATION, UUID.randomUUID(), Map.of()));
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> new AuditEntry(
                            action,
                            r.org,
                            r.user,
                            AuditTargetType.ORGANIZATION,
                            r.org.value(),
                            Map.of("role", "MEMBER")));
        }
    }

    @Test
    void rollsBackWhenAuditFails() {
        rows.put(r.org, r.user, OWNER, ACTIVE);
        var original = expect(r.get(r.path), 200);
        var owner = new OwnerJdbc(db).client();
        owner.sql("alter table iam.security_audit_log add constraint reject_test_actor check (actor_user_id <> '"
                        + r.user.value() + "') not valid")
                .update();
        try {
            expect(r.create(slug(), UUID.randomUUID()), 500);
            expect(r.patch(r.path, Map.of("slug", slug())), 500);
            assertThat(expect(r.get(r.path), 200)).isEqualTo(original);
            assertThat(expect(r.get("/v1/orgs"), 200).get("items")).hasSize(1);
        } finally {
            owner.sql("alter table iam.security_audit_log drop constraint reject_test_actor")
                    .update();
        }
    }
}
