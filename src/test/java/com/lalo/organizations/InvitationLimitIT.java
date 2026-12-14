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
@org.springframework.test.context.TestPropertySource(
        properties = {"lalo.organizations.max-invitations-per-day=5", "lalo.organizations.max-members=3"})
class InvitationLimitIT {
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

    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    org.springframework.data.redis.core.StringRedisTemplate redis;

    @Autowired
    com.lalo.organizations.internal.store.InvitationRepository repository;

    @Test
    void daily() {
        var key = UUID.randomUUID();
        var three = List.of("a@b.test", "b@b.test", "c@b.test");
        expect(invite("MEMBER", three, key), 200);
        assertThat(invite("MEMBER", three, key).getHeaders().getFirst("Idempotent-Replayed"))
                .isEqualTo("true");
        error(invite("d@b.test", "e@b.test", "f@b.test"), 429, "RATE_LIMITED");
        assertThat(expect(r.get(path), 200).get("items")).hasSize(3);
        expect(invite("a@b.test", "d@b.test", "e@b.test"), 200);
        expect(invite("a@b.test"), 200);
        org.mockito.Mockito.doThrow(new org.springframework.data.redis.RedisConnectionFailureException("test"))
                .when(redis)
                .opsForValue();
        error(invite("f@b.test"), 429, "RATE_LIMITED");
    }

    @Test
    void window() {
        error(
                invite("a@b.test", "b@b.test", "c@b.test", "d@b.test", "e@b.test", "f@b.test"),
                422,
                "INVITATION_BATCH_TOO_LARGE");
        expect(invite("a@b.test", "b@b.test", "c@b.test", "d@b.test"), 200);
        rows.jdbc().sql("""
 update org.invitation set created_at=now()-case left(email::text,1) when 'a' then interval '12 hours' when 'b' then interval '8 hours' else interval '1 hour' end,
 status=case when email='a@b.test' then 'ACCEPTED' else 'REVOKED' end,
 accepted_at=case when email='a@b.test' then now() end,accepted_by=case when email='a@b.test' then invited_by end,
 ended_at=case when email<>'a@b.test' then now() end where org_id=?
 """).param(r.org.value()).update();
        var response = invite("x@b.test", "y@b.test", "z@b.test");
        error(response, 429, "RATE_LIMITED");
        assertThat(Integer.parseInt(response.getHeaders().getFirst("Retry-After")))
                .isBetween(57595, 57600);
        var boundary = rows.jdbc()
                .sql("select max(created_at)+interval '24 hours' from org.invitation where org_id=?")
                .param(r.org.value())
                .query(java.sql.Timestamp.class)
                .single()
                .toInstant();
        assertThat(repository.quotaOpens(r.org, boundary, 0)).isEmpty();
        rows.jdbc()
                .sql("update org.invitation set created_at=now()-interval '25 hours' where org_id=?")
                .param(r.org.value())
                .update();
        expect(invite("x@b.test", "y@b.test", "z@b.test"), 200);
    }

    @Test
    void capacity() {
        for (int i = 0; i < 2; i++) rows.put(r.org, new UserId(UUID.randomUUID()), MEMBER, ACTIVE);
        error(invite("x@b.test"), 409, "MEMBER_LIMIT_REACHED");
    }

    @Test
    void race() throws Exception {
        try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 20; i++) {
                if (i > 0) setup();
                var gate = new java.util.concurrent.CyclicBarrier(2);
                var a = pool.submit(() -> {
                    gate.await();
                    return invite("a@b.test", "b@b.test", "c@b.test")
                            .getStatusCode()
                            .value();
                });
                var b = pool.submit(() -> {
                    gate.await();
                    return invite("d@b.test", "e@b.test", "f@b.test")
                            .getStatusCode()
                            .value();
                });
                assertThat(List.of(a.get(), b.get())).containsExactlyInAnyOrder(200, 429);
                assertThat(expect(r.get(path), 200).get("items")).hasSize(3);
            }
        }
    }
}
