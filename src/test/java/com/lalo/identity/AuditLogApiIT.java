package com.lalo.identity;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.*;

import com.lalo.identity.internal.audit.AuditLogReader;
import com.lalo.shared.*;
import fixture.db.OwnerJdbc;
import fixture.identity.*;
import fixture.organizations.MembershipRows;
import java.util.*;
import java.util.function.Function;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@AccessWebTest
class AuditLogApiIT {
    @Autowired
    MembershipRows members;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    PostgreSQLContainer db;

    @Autowired
    JsonMapper json;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    AuditLogReader reader;

    AccessRequests r;
    String path;

    @BeforeEach
    void init(@LocalServerPort int port) {
        r = new AccessRequests(port);
        path = path(r.org);
    }

    String path(OrgId org) {
        return "/v1/orgs/" + org.value() + "/audit-log";
    }

    JsonNode get(String url) {
        var response = r.get(url);
        assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(200);
        return json.readTree(response.getBody());
    }

    @ParameterizedTest
    @EnumSource(PermissionMatrix.Caller.class)
    void roleAndEmptyPage(PermissionMatrix.Caller caller) {
        caller.setup(members, r.org, r.user);
        var expected = caller.expected(Permission.AUDIT_READ);
        if (expected.equals("OK")) assertThat(get(path)).isEqualTo(json.readTree("""
{"items":[],"nextCursor":null}
"""));
        else AccessRequests.denied(r.get(path), path, expected);
    }

    @Test
    void pagingIsolationAndDemotion() {
        members.put(r.org, r.user, ADMIN, ACTIVE);
        var other = new OrgId(UUID.randomUUID());
        members.put(other, r.user, OWNER, ACTIVE);
        jdbc.sql(
                        "insert into iam.security_audit_log(id,org_id,action) select uuidv7(),?,'MEMBER_LEFT' from generate_series(1,120)")
                .param(r.org.value())
                .update();
        jdbc.sql("insert into iam.security_audit_log(id,action) values(uuidv7(),'SIGN_IN')")
                .update();
        var otherId = jdbc.sql(
                        "insert into iam.security_audit_log(id,org_id,occurred_at,action) values(uuidv7(),?,now()-interval '1 day','MEMBER_REMOVED') returning id")
                .param(other.value())
                .query(UUID.class)
                .single();
        var expected = jdbc.sql(
                        "select id::text from iam.security_audit_log where org_id=? order by occurred_at desc,id desc")
                .param(r.org.value())
                .query(String.class)
                .list();
        var seen = new ArrayList<String>();
        String url = path;
        for (int size : List.of(50, 50, 20)) {
            var result = get(url);
            assertThat(result.get("items").size()).isEqualTo(size);
            for (var item : result.get("items")) {
                seen.add(item.get("id").asString());
                assertThat(item).isEqualTo(json.readTree("""
{"id":"%s","occurredAt":"%s","action":"MEMBER_LEFT","actorUserId":null,"targetType":null,"targetId":null,"details":{}}
""".formatted(
                                seen.getLast(), item.get("occurredAt").asString())));
            }
            if (size == 20) {
                assertThat(result.get("nextCursor").isNull()).isTrue();
                break;
            }
            var query = "?limit=50&cursor=" + result.get("nextCursor").asString();
            url = path + query;
            var foreign = get(path(other) + query).get("items");
            assertThat(foreign.size()).isOne();
            assertThat(foreign.get(0).get("id").asString()).isEqualTo(otherId.toString());
            members.put(r.org, r.user, MEMBER, ACTIVE);
            AccessRequests.denied(r.get(url), path, "FORBIDDEN");
            members.put(r.org, r.user, ADMIN, REMOVED);
            AccessRequests.denied(r.get(url), path, "NOT_A_MEMBER");
            members.put(r.org, r.user, OWNER, ACTIVE);
        }
        assertThat(seen).containsExactlyElementsOf(expected);
    }

    @Test
    void invalidQuery() {
        members.put(r.org, r.user, OWNER, ACTIVE);
        for (var query : List.of("cursor=bad", "limit=0", "limit=101")) {
            var response = r.get(path + "?" + query);
            assertThat(response.getStatusCode().value()).isEqualTo(400);
            assertThat(response.getBody()).contains("VALIDATION_FAILED", query.split("=")[0]);
            if (query.startsWith("cursor")) assertThat(response.getBody()).contains("INVALID_FORMAT");
        }
    }

    @Test
    void cutoffUsesDatabaseTime() {
        var owner = new OwnerJdbc(db).client();
        for (int i : List.of(12, 13))
            owner.sql(
                            "select iam.create_security_audit_partition((date_trunc('month',now() at time zone 'UTC')-make_interval(months=>?))::date)")
                    .param(i)
                    .query(Boolean.class)
                    .single();
        tx.executeWithoutResult(status -> {
            status.setRollbackOnly();
            jdbc.sql("""
insert into iam.security_audit_log(id,org_id,action,occurred_at)
select uuidv7(),?,'MEMBER_LEFT',((now() at time zone 'UTC'-interval '1 year') at time zone 'UTC')+i*interval '1 microsecond' from generate_series(-1,1) i
""").param(r.org.value()).update();
            var first = reader.page(r.org, new CursorQuery(null, 1), Function.identity());
            var last = reader.page(r.org, new CursorQuery(first.nextCursor(), 1), Function.identity());
            assertThat(last.items()).hasSize(1);
            assertThat(last.nextCursor()).isNull();
            assertThat(last.items().getFirst().occurredAt())
                    .isEqualTo(first.items().getFirst().occurredAt().minusNanos(1000));
        });
    }
}
