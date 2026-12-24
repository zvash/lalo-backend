package com.lalo.search;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.*;

import com.lalo.organizations.events.*;
import fixture.FreshLogging;
import fixture.identity.*;
import fixture.organizations.MembershipRows;
import java.util.Locale;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.*;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;

@ExtendWith(OutputCaptureExtension.class)
class SearchLogPrivacyIT {
    @Nested
    @AccessWebTest
    @ExtendWith(FreshLogging.class)
    @DirtiesContext
    @TestPropertySource(properties = "logging.level.root=INFO")
    class Production {
        @Test
        void info(@LocalServerPort int port, @Autowired MembershipRows rows, CapturedOutput output) {
            check(port, rows, output);
        }
    }

    @Nested
    @AccessWebTest
    @ExtendWith(FreshLogging.class)
    @DirtiesContext
    @org.springframework.test.context.ActiveProfiles("local")
    @TestPropertySource(
            properties = {
                "management.server.port=0",
                "lalo.search.uris=http://127.0.0.1:9",
                "spring.docker.compose.enabled=false",
                "logging.level.org.springframework.web=DEBUG",
                "logging.level.com.lalo=DEBUG"
            })
    class Local {
        @Test
        void debug(@LocalServerPort int port, @Autowired MembershipRows rows, CapturedOutput output) {
            check(port, rows, output);
        }
    }

    void check(int port, MembershipRows rows, CapturedOutput output) {
        var r = new AccessRequests(port);
        rows.put(r.org, r.user, OWNER, ACTIVE);
        String path = "/v1/orgs/" + r.org.value() + "/search/";
        assertThat(r.get(path + "messages?q=CanaryWord+from:@canaryname")
                        .getStatusCode()
                        .value())
                .isEqualTo(200);
        assertThat(r.get(path + "members?q=CanaryNickname").getStatusCode().value())
                .isEqualTo(503);
        assertThat(r.get(path + "members?q[]=CanaryNickname").getStatusCode().value())
                .isEqualTo(503);
        var log = output.getAll().toLowerCase(Locale.ROOT);
        assertThat(log.contains("canaryword") || log.contains("canaryname") || log.contains("canarynickname"))
                .isFalse();
    }
}
