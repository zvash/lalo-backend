package comms.organizations;

import static comms.identity.spi.MembershipStatus.*;
import static comms.identity.spi.OrganizationRole.*;
import static fixture.organizations.OrgRequests.*;
import static org.assertj.core.api.Assertions.*;

import comms.identity.*;
import comms.identity.spi.*;
import comms.shared.*;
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
@org.springframework.context.annotation.Import(InvitationRows.class)
@org.springframework.test.context.TestPropertySource(properties = "comms.organizations.max-members=2")
class InvitationAcceptIT {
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
        provision();
    }

    @Autowired
    InvitationRows offers;

    OrgRequests guest;
    String email;
    UUID id;
    String preview;

    void provision() {
        guest = new OrgRequests(port);
        email = guest.token.substring(5) + "@probe.test";
        offer("ADMIN");
    }

    void offer(String role) {
        id = offers.create(r.org, r.user, email, role);
        preview = offers.path(r.org, id);
    }

    org.springframework.http.ResponseEntity<String> accept(OrgRequests actor) {
        return actor.send("POST", preview + "/accept", null, null);
    }

    @Test
    void acceptAndRetry() {
        var wrong = accept(r);
        error(wrong, 403, "INVITATION_EMAIL_MISMATCH");
        assertThat(wrong.getBody()).doesNotContain("instance", email);
        assertThat(offers.status(id)).isEqualTo("PENDING");
        rows.jdbc()
                .sql("update org.user_profile set email=? where user_id=?")
                .params(UUID.randomUUID() + "@stale.test", guest.user.value())
                .update();
        var accepted = accept(guest);
        assertThat(expect(accepted, 200).get("role").asString()).isEqualTo("ADMIN");
        assertThat(accepted.getHeaders().getCacheControl()).contains("no-store");
        error(accept(r), 409, "INVITATION_ALREADY_USED");
        expect(accept(guest), 200);
        oneAudit();
        expect(guest.leave(r.workspacePath), 204);
        error(accept(guest), 409, "INVITATION_ALREADY_USED");
        offer("MEMBER");
        assertThat(expect(accept(guest), 200).get("role").asString()).isEqualTo("MEMBER");
        offer("ADMIN");
        assertThat(expect(accept(guest), 200).get("role").asString()).isEqualTo("MEMBER");
        assertThat(offers.status(id)).isEqualTo("ACCEPTED");
    }

    void oneAudit() {
        assertThat(rows.jdbc()
                        .sql(
                                "select count(*) from iam.security_audit_log where org_id=? and target_id=? and actor_user_id=? and action='INVITATION_ACCEPTED' and target_type='INVITATION' and details->>'role'='ADMIN'")
                        .params(r.org.value(), id, guest.user.value())
                        .query(Integer.class)
                        .single())
                .isOne();
    }

    @Test
    void auth() {
        for (String auth : List.of("", "Bearer test-unverified-" + UUID.randomUUID())) {
            var req = r.client.post().uri(preview + "/accept");
            if (!auth.isEmpty()) req.header("Authorization", auth);
            var response = req.retrieve().toEntity(String.class);
            if (auth.isEmpty()) error(response, 401, "UNAUTHENTICATED");
            else error(response, 403, "EMAIL_NOT_VERIFIED");
            assertThat(response.getBody()).doesNotContain("instance", preview);
            assertThat(response.getHeaders().getCacheControl()).contains("no-store");
        }
        offers.expire(id);
        error(accept(guest), 410, "INVITATION_EXPIRED");
        offers.revoke(id);
        error(accept(guest), 404, "INVITATION_NOT_FOUND");
    }

    @Test
    void atCapacity() {
        rows.put(r.org, new UserId(UUID.randomUUID()), MEMBER, ACTIVE);
        error(accept(guest), 409, "MEMBER_LIMIT_REACHED");
        assertThat(offers.status(id)).isEqualTo("PENDING");
    }

    @Test
    void expiryWhileWaiting() throws Exception {
        try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            java.util.concurrent.Future<org.springframework.http.ResponseEntity<String>> result;
            try (var lock = new OrgLock(db, r.org)) {
                result = pool.submit(() -> accept(guest));
                org.awaitility.Awaitility.await().until(() -> LockWaits.count(db) == 1);
                offers.expire(id);
            }
            error(result.get(), 410, "INVITATION_EXPIRED");
        }
    }

    @Test
    void race() throws Exception {
        try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 20; i++) {
                if (i > 0) setup();
                var gate = new java.util.concurrent.CyclicBarrier(2);
                java.util.concurrent.Callable<Integer> call = () -> {
                    gate.await();
                    return accept(guest).getStatusCode().value();
                };
                var a = pool.submit(call);
                var b = pool.submit(call);
                assertThat(List.of(a.get(), b.get())).containsOnly(200);
                oneAudit();
            }
        }
    }

    @Test
    @org.junit.jupiter.api.DisplayName("ORG-05 ORG-17 requested names on acceptance")
    void requested() {
        var invalid = request("a..b");
        error(invalid, 400, "VALIDATION_FAILED");
        assertThat(invalid.getHeaders().getCacheControl()).contains("no-store");
        assertThat(invalid.getBody()).doesNotContain("instance");
        var holder = new UserId(UUID.randomUUID());
        for (var status : List.of(LEFT, REMOVED, ACTIVE)) {
            rows.put(r.org, holder, MEMBER, status);
            rows.jdbc()
                    .sql("update org.membership set username='ines' where org_id=? and user_id=?")
                    .params(r.org.value(), holder.value())
                    .update();
            if (status == ACTIVE) rows.put(r.org, r.user, OWNER, LEFT);
            error(request("INES"), 409, "USERNAME_TAKEN");
            assertThat(offers.status(id)).isEqualTo("PENDING");
            assertThat(rows.jdbc()
                            .sql(
                                    "select count(*) from iam.security_audit_log where target_id=? and action='INVITATION_ACCEPTED'")
                            .param(id)
                            .query(Integer.class)
                            .single())
                    .isZero();
        }
        assertThat(expect(request(" ANA "), 200).get("username").asString()).isEqualTo("ana");
        for (String next : List.of("ana", "renamed")) {
            expect(guest.leave(r.workspacePath), 204);
            offer("MEMBER");
            assertThat(expect(request(next), 200).get("username").asString()).isEqualTo(next);
        }
        offer("MEMBER");
        for (int i = 0; i < 2; i++)
            assertThat(expect(request("ines"), 200).get("username").asString()).isEqualTo("renamed");
    }

    org.springframework.http.ResponseEntity<String> request(String username) {
        return guest.send("POST", preview + "/accept", Map.of("username", username), null);
    }

    @Test
    void optionalBody() {
        expect(guest.send("POST", preview + "/accept", Map.of(), null), 200);
        expect(guest.send("POST", preview + "/accept", Collections.singletonMap("username", null), null), 200);
    }

    @Test
    void optionalJsonMediaType() {
        var plain = guest.client
                .post()
                .uri(preview + "/accept")
                .headers(h -> h.setBearerAuth(guest.token))
                .contentType(org.springframework.http.MediaType.TEXT_PLAIN)
                .body("plain")
                .retrieve()
                .toEntity(String.class);
        error(plain, 415, "UNSUPPORTED_MEDIA_TYPE");
        var empty = guest.client
                .post()
                .uri(preview + "/accept")
                .headers(h -> h.setBearerAuth(guest.token))
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .body("")
                .retrieve()
                .toEntity(String.class);
        expect(empty, 200);
    }
}
