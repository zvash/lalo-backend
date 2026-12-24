package com.lalo.search;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.*;

import com.lalo.organizations.events.*;
import fixture.identity.*;
import fixture.organizations.MembershipRows;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

@AccessWebTest
class SearchRateLimitIT {
    @Autowired
    MembershipRows rows;

    @LocalServerPort
    int port;

    @Test
    void sharedQuota() {
        var r = new AccessRequests(port);
        var path = "/v1/orgs/" + r.org.value() + "/search/";
        rows.put(r.org, r.user, OWNER, LEFT);
        assertThat(r.get(path + "members?q=a").getStatusCode().value()).isEqualTo(403);
        rows.put(r.org, r.user, OWNER, ACTIVE);
        for (int i = 0; i < 30; i++) {
            var reply = r.get(path + (i % 2 == 0 ? "members?q=a" : "messages?q=a"));
            assertThat(reply.getStatusCode().value()).isEqualTo(i % 2 == 0 ? 503 : 200);
            if (i % 2 == 0)
                assertThat(reply.getHeaders().getFirst("Retry-After")).isNotBlank();
        }
        var denied = r.get(path + "members?q=a");
        assertThat(denied.getStatusCode().value()).isEqualTo(429);
        assertThat(denied.getHeaders().getFirst("Retry-After")).isNotBlank();
    }
}
