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
class InvitationManageIT {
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

    @Autowired
    fixture.mail.ControlledMailSender sender;

    @Autowired
    org.springframework.data.redis.core.StringRedisTemplate redis;

    @BeforeEach
    void clear() {
        redis.delete(redis.keys("lalo:rl:invitation-preview:*"));
    }

    OrgRequests guest;
    String address, target, preview;
    UUID id;

    void create(String role) {
        guest = new OrgRequests(port);
        address = guest.token.substring(5) + "@probe.test";
        id = UUID.fromString(expect(invite(role, List.of(address), UUID.randomUUID()), 200)
                .at("/items/0/invitationId")
                .asString());
        target = path + "/" + id;
        preview = delivered(null);
    }

    String delivered(String previous) {
        org.awaitility.Awaitility.await()
                .until(() -> sender.text(address) != null
                        && !Objects.equals(sender.text(address), previous)
                        && rows.jdbc()
                                .sql("select token_hash is not null from org.invitation where id=?")
                                .param(id)
                                .query(Boolean.class)
                                .single());
        return "/v1/invitations/" + fixture.mail.Mailbox.tokenIn(sender.text(address));
    }

    void age(int minutes) {
        rows.jdbc()
                .sql(
                        "update org.invitation set last_sent_at=now()-?*interval '1 minute',expires_at=now()-?*interval '1 minute'+interval '168 hours' where id=?")
                .params(minutes, minutes, id)
                .update();
    }

    org.springframework.http.ResponseEntity<String> resend(UUID key) {
        return r.send("POST", target + "/resend", null, key);
    }

    org.springframework.http.ResponseEntity<String> revoke() {
        return r.send("DELETE", target, null, null);
    }

    org.springframework.http.ResponseEntity<String> accept() {
        return guest.send("POST", preview + "/accept", null, null);
    }

    @Test
    void renewal() {
        create("MEMBER");
        age(8 * 1440);
        error(r.get(preview), 410, "INVITATION_EXPIRED");
        var old = sender.text(address);
        sender.hold();
        try {
            var view = expect(resend(UUID.randomUUID()), 200);
            assertThat(java.time.Duration.between(
                            java.time.Instant.parse(view.path("lastSentAt").asString()),
                            java.time.Instant.parse(view.path("expiresAt").asString())))
                    .isEqualTo(java.time.Duration.ofDays(7));
            error(r.get(preview), 404, "INVITATION_NOT_FOUND");
            error(accept(), 404, "INVITATION_NOT_FOUND");
        } finally {
            sender.release();
        }
        preview = delivered(old);
        expect(r.get(preview), 200);
        expect(accept(), 200);
        error(revoke(), 409, "INVITATION_NOT_PENDING");
        error(resend(UUID.randomUUID()), 409, "INVITATION_NOT_PENDING");
        assertThat(expect(r.get(r.path + "/audit-log"), 200)
                        .path("items")
                        .valueStream()
                        .filter(a -> a.path("action").asString().equals("INVITATION_RESENT")))
                .hasSize(1);
    }

    @Test
    void permissionsAndReplay() {
        create("ADMIN");
        age(5);
        var key = UUID.randomUUID();
        var original = expect(resend(key), 200);
        var repeat = resend(key);
        assertThat(expect(repeat, 200)).isEqualTo(original);
        assertThat(repeat.getHeaders().getFirst("Idempotent-Replayed")).isEqualTo("true");
        rows.put(r.org, r.user, ADMIN, ACTIVE);
        error(resend(key), 403, "FORBIDDEN");
        error(resend(UUID.randomUUID()), 403, "FORBIDDEN");
        expect(revoke(), 204);
        expect(revoke(), 204);
        error(accept(), 404, "INVITATION_NOT_FOUND");
        rows.put(r.org, r.user, OWNER, ACTIVE);
        error(resend(UUID.randomUUID()), 409, "INVITATION_NOT_PENDING");
        assertThat(expect(r.get(r.path + "/audit-log"), 200).path("items")).hasSize(3);
        rows.put(r.org, r.user, MEMBER, ACTIVE);
        error(revoke(), 403, "FORBIDDEN");
        error(resend(UUID.randomUUID()), 403, "FORBIDDEN");
    }

    @Test
    void scope() {
        create("MEMBER");
        expect(revoke(), 204);
        error(r.get(preview), 404, "INVITATION_NOT_FOUND");
        error(accept(), 404, "INVITATION_NOT_FOUND");
        target = path + "/1-2-3-4-5";
        assertThat(expect(revoke(), 400).at("/errors/0/field").asString()).isEqualTo("id");
        expect(resend(UUID.randomUUID()), 400);
        var other = new OrgRequests(port);
        rows.put(other.org, r.user, OWNER, ACTIVE);
        target = other.path + "/invitations/" + id;
        error(resend(UUID.randomUUID()), 404, "INVITATION_NOT_FOUND");
        error(revoke(), 404, "INVITATION_NOT_FOUND");
    }

    @Test
    void limits() {
        create("MEMBER");
        var tooSoon = resend(UUID.randomUUID());
        error(tooSoon, 429, "RATE_LIMITED");
        assertThat(Integer.parseInt(tooSoon.getHeaders().getFirst("Retry-After")))
                .isBetween(290, 300);
        for (int i = 2; i <= 5; i++) {
            age(5);
            expect(resend(UUID.randomUUID()), 200);
        }
        error(resend(UUID.randomUUID()), 409, "INVITATION_SEND_LIMIT");
    }

    @Test
    void races() throws Exception {
        try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            for (boolean renew : List.of(true, false))
                for (int round = 0; round < 20; round++) {
                    create("MEMBER");
                    age(6);
                    var gate = new java.util.concurrent.CyclicBarrier(2);
                    var a = pool.submit(() -> {
                        gate.await();
                        return accept().getStatusCode().value();
                    });
                    var b = pool.submit(() -> {
                        gate.await();
                        return (renew ? resend(UUID.randomUUID()) : revoke())
                                .getStatusCode()
                                .value();
                    });
                    int status = a.get();
                    assertThat(List.of(status, b.get())).isIn(List.of(200, 409), List.of(404, renew ? 200 : 204));
                    assertThat(rows.jdbc()
                                    .sql(
                                            "select count(*) from org.membership where org_id=? and user_id=? and status='ACTIVE'")
                                    .params(r.org.value(), guest.user.value())
                                    .query(Integer.class)
                                    .single())
                            .isEqualTo(status == 200 ? 1 : 0);
                }
        }
    }
}
