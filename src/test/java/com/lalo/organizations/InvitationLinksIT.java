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
class InvitationLinksIT {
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

    @Test
    void hashesOnly() throws Exception {
        var token = preview.substring(preview.lastIndexOf('/') + 1);
        assertThat(offers.hash(id))
                .isEqualTo(java.security.MessageDigest.getInstance("SHA-256")
                        .digest(Base64.getUrlDecoder().decode(token)));
        for (var table : List.of("org.invitation", "notify.email_log", "modulith.event_publication"))
            assertThat(rows.jdbc()
                            .sql("select count(*) from " + table + " t where strpos(to_jsonb(t)::text,?)>0")
                            .param(token)
                            .query(Integer.class)
                            .single())
                    .isZero();
        assertThatThrownBy(() -> offers.links().issueLink(r.org, id, 1))
                .isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
        assertThat(offers.path(r.org, id)).isNotEqualTo(preview);
        error(r.get(preview), 404, "INVITATION_NOT_FOUND");
    }

    @Test
    void stale() {
        var hash = offers.hash(id);
        rows.organizationStatus(r.org, "SUSPENDED");
        assertThat(offers.issue(r.org, id, 1)).isEmpty();
        rows.organizationStatus(r.org, "ACTIVE");
        rows.jdbc()
                .sql("update org.invitation set send_number=2 where id=?")
                .param(id)
                .update();
        assertThat(offers.issue(r.org, id, 1)).isEmpty();
        offers.expire(id);
        assertThat(offers.issue(r.org, id, 2)).isEmpty();
        offers.revoke(id);
        assertThat(offers.issue(r.org, id, 2)).isEmpty();
        assertThat(offers.hash(id)).isEqualTo(hash);
        offer("MEMBER");
        expect(guest.send("POST", preview + "/accept", null, null), 200);
        assertThat(offers.issue(r.org, id, 1)).isEmpty();
    }
}
