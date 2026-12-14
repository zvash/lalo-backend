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
@org.springframework.context.annotation.Import(InvitationRows.class)
class InvitationPreviewIT {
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

    @Autowired
    org.springframework.data.redis.core.StringRedisTemplate redis;

    @org.junit.jupiter.api.AfterEach
    @BeforeEach
    void clearBucket() {
        redis.delete(redis.keys("lalo:rl:invitation-preview:*"));
    }

    @Test
    void publicPreview() {
        rows.put(r.org, r.user, OWNER, LEFT);
        rows.jdbc()
                .sql("update org.user_profile set display_name='Changed' where user_id=?")
                .param(r.user.value())
                .update();
        var subject = UUID.randomUUID().toString();
        for (var auth : List.of("", "Bearer invalid", "Bearer test-" + subject)) {
            var req = r.client.get().uri(preview);
            if (!auth.isEmpty()) req.header("Authorization", auth);
            var response = req.retrieve().toEntity(String.class);
            var body = expect(response, 200);
            assertThat(body.propertyNames()).containsExactlyInAnyOrder("organizationName", "inviterName", "expiresAt");
            assertThat(body.get("inviterName").asString()).isEqualTo("Changed");
            assertThat(response.getHeaders().getCacheControl()).contains("no-store");
        }
        assertThat(rows.jdbc()
                        .sql("select count(*) from org.user_profile where email=?")
                        .param(subject + "@probe.test")
                        .query(Integer.class)
                        .single())
                .isZero();
    }

    @Test
    void states() {
        offers.expire(id);
        var expired = r.get(preview);
        error(expired, 410, "INVITATION_EXPIRED");
        assertThat(expired.getBody()).doesNotContain("instance", preview);
        assertThat(expired.getHeaders().getCacheControl()).contains("no-store");
        offers.revoke(id);
        error(r.get(preview), 404, "INVITATION_NOT_FOUND");
        offer("MEMBER");
        expect(guest.send("POST", preview + "/accept", null, null), 200);
        error(r.get(preview), 409, "INVITATION_ALREADY_USED");
        error(r.get("/v1/invitations/" + "A".repeat(43)), 404, "INVITATION_NOT_FOUND");
    }

    @Test
    void beforeValidation() {
        for (int i = 0; i < 30; i++) error(r.get("/v1/invitations/invalid"), 404, "INVITATION_NOT_FOUND");
        var denied = r.get(preview);
        error(denied, 429, "RATE_LIMITED");
        assertThat(denied.getHeaders().getFirst("Retry-After")).isNotBlank();
    }
}
