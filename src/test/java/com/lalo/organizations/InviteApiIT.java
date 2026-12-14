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
class InviteApiIT {
    @Autowired
    MembershipRows rows;

    @Autowired
    PostgreSQLContainer db;

    @LocalServerPort
    int port;

    OrgRequests r;
    String path;

    @BeforeEach
    void setup() {
        r = new OrgRequests(port);
        path = r.path + "/invitations";
        rows.put(r.org, r.user, OWNER, ACTIVE);
    }

    org.springframework.http.ResponseEntity<String> invite(String role, List<String> emails, UUID key) {
        return r.send("POST", path, Map.of("role", role, "emails", emails), key);
    }

    org.springframework.http.ResponseEntity<String> invite(String... emails) {
        return invite("MEMBER", List.of(emails), UUID.randomUUID());
    }

    @Test
    void batch() {
        for (int n : List.of(0, 51)) {
            var error = expect(invite("MEMBER", Collections.nCopies(n, "a@b.test"), UUID.randomUUID()), 400);
            assertThat(error.at("/errors/0/reason").asString()).isEqualTo("SIZE");
        }
        assertThat(expect(invite("OWNER", List.of("a@b.test"), UUID.randomUUID()), 400)
                        .at("/errors/0/field")
                        .asString())
                .isEqualTo("role");
        expect(invite("ok@b.test", "bad"), 400);
        assertThat(expect(r.get(path), 200).get("items")).isEmpty();
        assertThat(expect(
                                invite(
                                        "MEMBER",
                                        java.util.stream.IntStream.range(0, 50)
                                                .mapToObj(i -> i + "@b.test")
                                                .toList(),
                                        UUID.randomUUID()),
                                200)
                        .get("items"))
                .hasSize(50);
    }

    @Test
    void permissionsAndReplay() {
        var key = UUID.randomUUID();
        var emails = List.of("one@foo.test");
        expect(invite("ADMIN", emails, key), 200);
        assertThat(invite("ADMIN", emails, key).getHeaders().getFirst("Idempotent-Replayed"))
                .isEqualTo("true");
        rows.put(r.org, r.user, ADMIN, ACTIVE);
        error(invite("ADMIN", emails, key), 403, "FORBIDDEN");
        error(invite("ADMIN", List.of("two@foo.test"), UUID.randomUUID()), 403, "FORBIDDEN");
        expect(invite("two@foo.test"), 200);
        rows.put(r.org, r.user, MEMBER, ACTIVE);
        error(invite("ADMIN", emails, key), 403, "FORBIDDEN");
        error(invite("three@foo.test"), 403, "FORBIDDEN");
        for (var status : List.of(LEFT, REMOVED)) {
            rows.put(r.org, r.user, MEMBER, status);
            error(invite("three@foo.test"), 403, "NOT_A_MEMBER");
        }
        error(new OrgRequests(port).send("POST", path, Map.of(), UUID.randomUUID()), 404, "ORGANIZATION_NOT_FOUND");
    }

    @Test
    void skipsAndReplaces() {
        var former = new OrgRequests(port);
        rows.put(r.org, former.user, MEMBER, LEFT);
        var first = expect(invite("ADMIN", List.of("A@Foo.test"), UUID.randomUUID()), 200);
        var items = expect(
                        invite(
                                " A@foo.TEST ",
                                "a@foo.test",
                                r.token.substring(5) + "@PROBE.test",
                                former.token.substring(5) + "@probe.test"),
                        200)
                .get("items");
        assertThat(items).hasSize(3);
        assertThat(items.at("/0/result").asString()).isEqualTo("ALREADY_INVITED");
        assertThat(items.at("/1/result").asString()).isEqualTo("ALREADY_MEMBER");
        assertThat(items.at("/1/invitationId").isNull()).isTrue();
        assertThat(items.at("/1/expiresAt").isNull()).isTrue();
        assertThat(items.at("/2/result").asString()).isEqualTo("INVITED");
        var audit = expect(r.get(r.path + "/audit-log"), 200).get("items");
        assertThat(audit).hasSize(2);
        assertThat(audit.at("/1/details/role").asString()).isEqualTo("ADMIN");
        rows.jdbc()
                .sql(
                        "update org.invitation set last_sent_at=now()-interval '8 days',expires_at=now()-interval '1 day' where id=?")
                .param(UUID.fromString(first.at("/items/0/invitationId").asString()))
                .update();
        assertThat(expect(invite("a@foo.test"), 200).at("/items/0/result").asString())
                .isEqualTo("INVITED");
        assertThat(expect(r.get(path + "?status=EXPIRED"), 200)
                        .at("/items/0/role")
                        .asString())
                .isEqualTo("ADMIN");
    }

    @Test
    void rechecksAfterWaiting() throws Exception {
        rows.put(r.org, r.user, ADMIN, ACTIVE);
        try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            java.util.concurrent.Future<org.springframework.http.ResponseEntity<String>> result;
            try (var lock = new OrgLock(db, r.org)) {
                lock.demote(r.org, r.user);
                result = pool.submit(() -> invite("one@foo.test"));
                org.awaitility.Awaitility.await().until(() -> LockWaits.count(db) == 1);
            }
            error(result.get(), 403, "FORBIDDEN");
        }
    }
}
