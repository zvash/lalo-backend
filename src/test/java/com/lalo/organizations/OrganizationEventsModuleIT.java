package com.lalo.organizations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lalo.PostgresTestConfiguration;
import com.lalo.organizations.events.*;
import com.lalo.organizations.internal.membership.*;
import com.lalo.organizations.internal.organization.*;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import com.lalo.shared.UuidV7;
import fixture.organizations.MembershipRows;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.PublishedEvents;
import org.springframework.modulith.test.Scenario;
import org.springframework.test.util.AopTestUtils;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import(PostgresTestConfiguration.class)
class OrganizationEventsModuleIT {
    @org.springframework.test.context.bean.override.mockito.MockitoBean
    org.springframework.security.oauth2.jwt.JwtDecoder decoder;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    UuidV7 ids;

    @Autowired
    OrganizationService organizations;

    final UserId owner = new UserId(UUID.randomUUID());

    @org.junit.jupiter.api.BeforeEach
    void profile() {
        new fixture.organizations.MembershipRows(jdbc).profile(owner);
    }

    @Test
    void creation(Scenario scenario, org.springframework.modulith.test.PublishedEvents events) {
        var request = new NewOrganization("Acme", fixture.organizations.OrgRequests.slug(), null);
        scenario.stimulate(() -> organizations.create(owner, request))
                .andWaitForEventOfType(MemberJoined.class)
                .matching(e -> e.userId().equals(owner))
                .toArriveAndVerify(e -> {
                    assertThat(e.role()).isEqualTo(MemberRole.OWNER);
                    assertThat(events.ofType(OrganizationCreated.class))
                            .containsExactly(new OrganizationCreated(e.orgId(), owner));
                });
        assertThatThrownBy(() -> organizations.create(owner, request)).hasMessage("SLUG_TAKEN");
        assertThat(events.ofType(MemberJoined.class)).hasSize(1);
        assertThat(events.ofType(OrganizationCreated.class)).hasSize(1);
    }

    @Autowired
    MembershipService memberships;

    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    com.lalo.identity.SecurityAuditLog audit;

    final OrgId org = new OrgId(UUID.randomUUID());
    final UserId member = new UserId(UUID.randomUUID());

    void seed() {
        var rows = new MembershipRows(jdbc);
        rows.put(
                org,
                owner,
                com.lalo.identity.spi.OrganizationRole.OWNER,
                com.lalo.identity.spi.MembershipStatus.ACTIVE);
        rows.put(
                org,
                member,
                com.lalo.identity.spi.OrganizationRole.MEMBER,
                com.lalo.identity.spi.MembershipStatus.ACTIVE);
    }

    @Test
    void removal(Scenario scenario) {
        seed();
        scenario.stimulate(() -> memberships.remove(owner, org, member))
                .andWaitForEventOfType(MemberRemoved.class)
                .toArriveAndVerify(e -> assertThat(e).isEqualTo(new MemberRemoved(org, member, RemovalReason.REMOVED)));
    }

    @Test
    void departure(Scenario scenario) {
        seed();
        scenario.stimulate(() -> memberships.leave(member, org))
                .andWaitForEventOfType(MemberRemoved.class)
                .toArriveAndVerify(e -> assertThat(e).isEqualTo(new MemberRemoved(org, member, RemovalReason.LEFT)));
    }

    @Test
    void promotion(Scenario scenario) {
        seed();
        scenario.stimulate(() -> memberships.changeRole(owner, org, member, MemberRole.ADMIN))
                .andWaitForEventOfType(MemberRoleChanged.class)
                .toArriveAndVerify(e -> assertThat(e)
                        .isEqualTo(new MemberRoleChanged(org, member, MemberRole.MEMBER, MemberRole.ADMIN)));
    }

    @Test
    void noEventsForFailures(PublishedEvents events) {
        seed();
        memberships.changeRole(owner, org, member, MemberRole.MEMBER);
        assertThatThrownBy(() -> memberships.leave(owner, org)).hasMessage("LAST_OWNER");
        assertThatThrownBy(() -> memberships.remove(member, org, owner)).hasMessage("FORBIDDEN");
        Mockito.doThrow(new IllegalStateException("audit failed"))
                .when(AopTestUtils.<com.lalo.identity.SecurityAuditLog>getUltimateTargetObject(audit))
                .append(Mockito.any());
        assertThatThrownBy(() -> memberships.remove(owner, org, member)).hasMessage("audit failed");
        assertThat(jdbc.sql("select status from org.membership where org_id=? and user_id=?")
                        .params(org.value(), member.value())
                        .query(String.class)
                        .single())
                .isEqualTo("ACTIVE");
        assertThat(events.ofType(MemberRemoved.class)).isEmpty();
        assertThat(events.ofType(MemberRoleChanged.class)).isEmpty();
    }
}
