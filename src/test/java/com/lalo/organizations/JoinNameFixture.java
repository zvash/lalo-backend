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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.testcontainers.postgresql.PostgreSQLContainer;

abstract class JoinNameFixture {
    @Autowired
    MembershipRows rows;

    @Autowired
    PostgreSQLContainer db;

    @Autowired
    InvitationRows offers;

    @LocalServerPort
    int port;

    OrgRequests r;

    @BeforeEach
    void setup() {
        r = new OrgRequests(port);
        rows.put(r.org, r.user, OWNER, ACTIVE);
    }

    void display(OrgRequests g, String name) {
        rows.jdbc()
                .sql("update org.user_profile set display_name=? where user_id=?")
                .params(name, g.user.value())
                .update();
    }

    String name(OrgRequests g) {
        return rows.jdbc()
                .sql("select username from org.membership where org_id=? and user_id=?")
                .params(r.org.value(), g.user.value())
                .query(String.class)
                .single();
    }

    String path(OrgRequests g) {
        return offers.path(r.org, offers.create(r.org, r.user, g.token.substring(5) + "@probe.test", "MEMBER"))
                + "/accept";
    }

    org.springframework.http.ResponseEntity<String> join(OrgRequests g) {
        return g.send("POST", path(g), null, null);
    }
}
