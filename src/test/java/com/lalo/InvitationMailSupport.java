package com.lalo;

import static fixture.organizations.OrgRequests.*;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

import com.lalo.notifications.internal.store.EmailLogRepository;
import com.lalo.organizations.events.InvitationCreated;
import fixture.events.EventProbe;
import fixture.mail.*;
import fixture.organizations.*;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

@org.springframework.boot.test.context.SpringBootTest(
        webEnvironment = org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({
    InvitationMailSupport.MailPostgres.class,
    ValkeyTestConfiguration.class,
    fixture.web.ProbeConfiguration.class,
    fixture.identity.AccessProbeConfiguration.class,
    MailTestConfiguration.Relay.class,
    EventProbe.class,
    InvitationRows.class
})
@TestPropertySource(
        properties = {"lalo.events.resubmission.lock-at-least-for=0s", "lalo.events.resubmission.min-age=0s"})
abstract class InvitationMailSupport {
    // The retry job processes all failed publications. Give it its own database.
    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods = false)
    static class MailPostgres extends PostgresTestConfiguration {
        @org.springframework.context.annotation.Bean
        @Override
        org.testcontainers.postgresql.PostgreSQLContainer postgres() {
            return container();
        }
    }

    @Autowired
    Mailbox box;

    @Autowired
    ControlledMailSender sender;

    @Autowired
    InvitationRows offers;

    @Autowired
    MembershipRows rows;

    @Autowired
    EventProbe probe;

    @Autowired
    MeterRegistry meters;

    @Autowired
    EmailLogRepository log;

    @LocalServerPort
    int port;

    OrgRequests owner;
    String address;
    UUID id;

    @BeforeEach
    void setup() {
        owner = new OrgRequests(port);
        rows.put(
                owner.org,
                owner.user,
                com.lalo.identity.spi.OrganizationRole.OWNER,
                com.lalo.identity.spi.MembershipStatus.ACTIVE);
        address = UUID.randomUUID() + "@acme.test";
    }

    void create() {
        id = offers.create(owner.org, owner.user, address, "MEMBER");
    }

    String key() {
        return "invitation:" + id + ":1";
    }

    void publish() {
        probe.publish(new InvitationCreated(id, owner.org, owner.user));
    }

    double count(String name) {
        return meters.get("lalo.email." + name)
                .tag("template", "invitation")
                .counter()
                .count();
    }

    void outcome(String state, int attempts) {
        await().atMost(java.time.Duration.ofSeconds(25)).untilAsserted(() -> {
            assertThat(rows.jdbc()
                            .sql(
                                    "select status||':'||attempts from notify.email_log where org_id=? and dedupe_key=? and to_user_id is null")
                            .params(owner.org.value(), key())
                            .query(String.class)
                            .optional())
                    .contains(state + ":" + attempts);
            var publications = rows.jdbc()
                    .sql("select status from modulith.event_publication where serialized_event like ?")
                    .param("%" + id + "%")
                    .query(String.class)
                    .list();
            if (state.equals("FAILED")) assertThat(publications).containsExactly("FAILED");
            else assertThat(publications).isEmpty();
        });
    }
}
