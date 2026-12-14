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
class InvitationListIT {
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
    void scopedPages() {
        expect(invite("a@foo.test", "b@foo.test"), 200);
        expect(invite("new@foo.test"), 200);
        var first = expect(r.get(path + "?limit=1"), 200);
        assertThat(first.at("/items/0/email").asString()).isEqualTo("new@foo.test");
        var cursor = first.get("nextCursor").asString();
        rows.put(r.org, r.user, ADMIN, ACTIVE);
        var next = expect(r.get(path + "?cursor=" + cursor), 200);
        assertThat(next.get("items")).hasSize(2);
        assertThat(next.at("/items/0/id").asString())
                .isGreaterThan(next.at("/items/1/id").asString());
        var other = new OrgRequests(port);
        rows.put(other.org, r.user, OWNER, ACTIVE);
        assertThat(expect(r.get(other.path + "/invitations?cursor=" + cursor), 400)
                        .at("/errors/0/field")
                        .asString())
                .isEqualTo("cursor");
        String bad = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(new String(Base64.getUrlDecoder().decode(cursor))
                        .replace("createdAtDesc", "wrong")
                        .getBytes());
        expect(r.get(path + "?cursor=" + bad), 400);
        assertThat(expect(r.get(path + "?status=BAD"), 400)
                        .at("/errors/0/field")
                        .asString())
                .isEqualTo("status");
        rows.jdbc()
                .sql(
                        "update org.invitation set last_sent_at=now()-interval '8 days',expires_at=now()-interval '1 day' where org_id=?")
                .param(r.org.value())
                .update();
        assertThat(expect(r.get(path + "?status=PENDING"), 200).get("items")).isEmpty();
        assertThat(expect(r.get(path + "?status=EXPIRED"), 200).get("items")).hasSize(3);
        rows.put(r.org, r.user, MEMBER, ACTIVE);
        error(r.get(path), 403, "FORBIDDEN");
    }
}
