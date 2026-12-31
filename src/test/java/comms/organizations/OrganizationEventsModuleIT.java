package comms.organizations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import comms.PostgresTestConfiguration;
import comms.organizations.events.*;
import comms.organizations.internal.membership.*;
import comms.organizations.internal.organization.*;
import comms.shared.ApiException;
import comms.shared.OrgId;
import comms.shared.UserId;
import comms.shared.UuidV7;
import fixture.organizations.MembershipRows;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.PublishedEvents;
import org.springframework.modulith.test.Scenario;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

@org.springframework.test.context.TestPropertySource(properties = "comms.organizations.max-members=3")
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
        var request = new NewOrganization("Acme", fixture.organizations.OrgRequests.slug(), null, null);
        scenario.stimulate(() -> organizations.create(owner, request))
                .andWaitForEventOfType(MemberJoined.class)
                .matching(e -> e.userId().equals(owner))
                .toArriveAndVerify(e -> {
                    assertThat(e.role()).isEqualTo(MemberRole.ADMIN);
                    assertThat(events.ofType(WorkspaceCreated.class))
                            .containsExactly(new WorkspaceCreated(e.workspaceId(), owner));
                    assertThat(events.ofType(OrganizationCreated.class))
                            .containsExactly(new OrganizationCreated(
                                    new OrgId(jdbc.sql("select id from org.organization where slug=?")
                                            .param(request.slug())
                                            .query(UUID.class)
                                            .single()),
                                    owner));
                });
        assertThatThrownBy(() -> organizations.create(owner, request)).hasMessage("SLUG_TAKEN");
        assertThat(events.ofType(MemberJoined.class)).hasSize(1);
        assertThat(events.ofType(OrganizationCreated.class)).hasSize(1);
    }

    @Autowired
    MembershipService memberships;

    @Autowired
    WorkspaceService spaces;

    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    comms.identity.SecurityAuditLog audit;

    OrgId org;
    final UserId member = new UserId(UUID.randomUUID());

    @Autowired
    comms.organizations.internal.invitation.InvitationService invites;

    @Test
    void createdOffers(Scenario scenario, PublishedEvents events) {
        seed();
        var emails = List.of("a@foo.test", "b@foo.test", "c@foo.test");
        var role = comms.organizations.internal.invitation.InvitationRole.MEMBER;
        scenario.stimulate(() -> invites.invite(owner, org, emails, role))
                .andWaitForEventOfType(InvitationCreated.class)
                .matching(e -> e.orgId().equals(org))
                .toArrive();
        var skipped = invites.invite(owner, org, emails, role);
        assertThat(events.ofType(InvitationCreated.class))
                .containsExactlyInAnyOrderElementsOf(skipped.stream()
                        .map(i -> new InvitationCreated(i.invitationId(), org, owner))
                        .toList());
        assertThat(InvitationCreated.class.getRecordComponents()).hasSize(3);
    }

    @Test
    void auditRollback(PublishedEvents events) {
        seed();
        Mockito.doCallRealMethod()
                .doThrow(new IllegalStateException("audit failed"))
                .when(AopTestUtils.<comms.identity.SecurityAuditLog>getUltimateTargetObject(audit))
                .append(Mockito.any());
        assertThatThrownBy(() -> invites.invite(
                        owner,
                        org,
                        List.of("a@foo.test", "b@foo.test"),
                        comms.organizations.internal.invitation.InvitationRole.ADMIN))
                .hasMessage("audit failed");
        assertThat(jdbc.sql("select count(*) from org.invitation where org_id=?")
                        .param(org.value())
                        .query(Integer.class)
                        .single())
                .isZero();
        assertThat(events.ofType(InvitationCreated.class)).isEmpty();
    }

    @Autowired
    InvitationLinks links;

    @Autowired
    TransactionTemplate invitationTx;

    @Test
    void acceptEvents(Scenario scenario, PublishedEvents events) {
        seed();
        var user = new UserId(UUID.randomUUID());
        new MembershipRows(jdbc).profile(user);
        var me = new comms.identity.CurrentUser(user, user.value() + "@FIXTURE.test");
        var fixtures = new fixture.organizations.InvitationRows(jdbc, invitationTx, links);
        var id = fixtures.create(org, owner, me.email().toLowerCase(java.util.Locale.ROOT), "ADMIN");
        var token = fixtures.issue(org, id, 1).orElseThrow().url().getFragment();
        scenario.stimulate(() -> invites.accept(me, token, null))
                .andWaitForEventOfType(MemberJoined.class)
                .matching(e -> e.userId().equals(user))
                .toArrive();
        invites.accept(me, token, null);
        assertThat(events.ofType(MemberJoined.class))
                .containsExactly(new MemberJoined(MembershipRows.workspace(org), user, MemberRole.ADMIN));
    }

    @Test
    void acceptRollback(PublishedEvents events) {
        seed();
        var user = new UserId(UUID.randomUUID());
        new MembershipRows(jdbc).profile(user);
        var me = new comms.identity.CurrentUser(user, user.value() + "@fixture.test");
        var fixtures = new fixture.organizations.InvitationRows(jdbc, invitationTx, links);
        var id = fixtures.create(org, owner, me.email(), "MEMBER");
        var token = fixtures.issue(org, id, 1).orElseThrow().url().getFragment();
        Mockito.doThrow(new IllegalStateException("audit failed"))
                .when(AopTestUtils.<comms.identity.SecurityAuditLog>getUltimateTargetObject(audit))
                .append(Mockito.any());
        assertThatThrownBy(() -> invites.accept(me, token, null)).hasMessage("audit failed");
        assertThat(fixtures.status(id)).isEqualTo("PENDING");
        assertThat(events.ofType(MemberJoined.class)).isEmpty();
    }

    void seed() {
        org = new OrgId(ids.generateId());
        var rows = new MembershipRows(jdbc);
        rows.put(org, owner, comms.identity.spi.OrganizationRole.OWNER, comms.identity.spi.MembershipStatus.ACTIVE);
        rows.put(org, member, comms.identity.spi.OrganizationRole.MEMBER, comms.identity.spi.MembershipStatus.ACTIVE);
    }

    @Test
    void removal(Scenario scenario) {
        seed();
        scenario.stimulate(() -> memberships.remove(owner, MembershipRows.workspace(org), member))
                .andWaitForEventOfType(MemberRemoved.class)
                .toArriveAndVerify(e -> assertThat(e)
                        .isEqualTo(new MemberRemoved(
                                MembershipRows.workspace(org), member, RemovalReason.REMOVED_FROM_ORGANIZATION)));
    }

    @Test
    void departure(Scenario scenario) {
        seed();
        scenario.stimulate(() -> memberships.leave(member, MembershipRows.workspace(org)))
                .andWaitForEventOfType(MemberRemoved.class)
                .toArriveAndVerify(e -> assertThat(e)
                        .isEqualTo(new MemberRemoved(
                                MembershipRows.workspace(org), member, RemovalReason.LEFT_ORGANIZATION)));
    }

    @Test
    void promotion(Scenario scenario) {
        seed();
        scenario.stimulate(() -> spaces.changeRole(owner, MembershipRows.workspace(org), member, MemberRole.ADMIN))
                .andWaitForEventOfType(MemberRoleChanged.class)
                .toArriveAndVerify(e -> assertThat(e)
                        .isEqualTo(new MemberRoleChanged(
                                MembershipRows.workspace(org), member, MemberRole.MEMBER, MemberRole.ADMIN)));
    }

    @Test
    void noEventsForFailures(PublishedEvents events) {
        seed();
        memberships.changeRole(owner, MembershipRows.workspace(org), member, MemberRole.MEMBER);
        assertThatThrownBy(() -> memberships.leave(owner, MembershipRows.workspace(org)))
                .hasMessage("LAST_OWNER");
        assertThatThrownBy(() -> memberships.remove(member, MembershipRows.workspace(org), owner))
                .hasMessage("FORBIDDEN");
        Mockito.doThrow(new IllegalStateException("audit failed"))
                .when(AopTestUtils.<comms.identity.SecurityAuditLog>getUltimateTargetObject(audit))
                .append(Mockito.any());
        assertThatThrownBy(() -> memberships.remove(owner, MembershipRows.workspace(org), member))
                .hasMessage("audit failed");
        assertThat(jdbc.sql("select status from org.organization_member where org_id=? and user_id=?")
                        .params(org.value(), member.value())
                        .query(String.class)
                        .single())
                .isEqualTo("ACTIVE");
        assertThat(events.ofType(MemberRemoved.class)).isEmpty();
        assertThat(events.ofType(MemberRoleChanged.class)).isEmpty();
    }

    @Autowired
    TransactionTemplate tx;

    UserId candidate() {
        var user = new UserId(ids.generateId());
        new MembershipRows(jdbc).profile(user);
        return user;
    }

    boolean join(UserId user) {
        return tx.execute(status -> memberships.join(org, user, MemberRole.ADMIN));
    }

    @Test
    void limitAndRejoin(PublishedEvents events) {
        seed();
        var third = candidate();
        var fourth = candidate();
        assertThatThrownBy(() -> memberships.join(org, third, MemberRole.ADMIN))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(join(third)).isTrue();
        assertThat(join(member)).isFalse();
        assertThatThrownBy(() -> join(fourth)).hasMessage("MEMBER_LIMIT_REACHED");
        assertThat(jdbc.sql("select role from org.organization_member where org_id=? and user_id=?")
                        .params(org.value(), member.value())
                        .query(String.class)
                        .single())
                .isEqualTo("MEMBER");
        assertThat(jdbc.sql("select count(*) from org.organization_member where org_id=?")
                        .param(org.value())
                        .query(Integer.class)
                        .single())
                .isEqualTo(3);
        memberships.leave(member, MembershipRows.workspace(org));
        memberships.remove(owner, MembershipRows.workspace(org), third);
        assertThat(join(fourth)).isTrue();
        assertThat(join(member)).isTrue();
        assertThat(jdbc.sql("""
            select role='ADMIN' and status='ACTIVE' and ended_at is null and ended_by is null
            from org.organization_member where org_id=? and user_id=?
            """)
                        .params(org.value(), member.value())
                        .query(Boolean.class)
                        .single())
                .isTrue();
        assertThat(events.ofType(MemberJoined.class))
                .containsExactly(
                        new MemberJoined(MembershipRows.workspace(org), third, MemberRole.ADMIN),
                        new MemberJoined(MembershipRows.workspace(org), fourth, MemberRole.ADMIN),
                        new MemberJoined(MembershipRows.workspace(org), member, MemberRole.ADMIN));
    }

    @org.junit.jupiter.api.RepeatedTest(10)
    void lastPlace() throws Exception {
        seed();
        assertThat(jdbc.sql("select count(*) from org.organization_member where org_id=?")
                        .param(org.value())
                        .query(Integer.class)
                        .single())
                .isEqualTo(2);
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var tasks = List.of(candidate(), candidate()).stream()
                    .map(user -> pool.submit(() -> tx.execute(status -> {
                        try {
                            barrier.await(10, TimeUnit.SECONDS);
                        } catch (Exception e) {
                            throw new IllegalStateException(e);
                        }
                        return memberships.join(org, user, MemberRole.ADMIN);
                    })))
                    .toList();
            int won = 0;
            for (var task : tasks) {
                try {
                    assertThat(task.get()).isTrue();
                    won++;
                } catch (ExecutionException e) {
                    assertThat(e.getCause()).isInstanceOf(ApiException.class).hasMessage("MEMBER_LIMIT_REACHED");
                }
            }
            assertThat(won).isOne();
            assertThat(jdbc.sql("select count(*) from org.organization_member where org_id=? and status='ACTIVE'")
                            .param(org.value())
                            .query(Integer.class)
                            .single())
                    .isEqualTo(3);
        }
    }

    @Test
    void managementEvents(Scenario scenario, PublishedEvents events) {
        seed();
        var offers = new fixture.organizations.InvitationRows(jdbc, invitationTx, links);
        var id = offers.create(org, owner, "a@b.test", "MEMBER");
        offers.expire(id);
        scenario.stimulate(() -> invites.resend(owner, org, id))
                .andWaitForEventOfType(InvitationResent.class)
                .matching(e -> e.invitationId().equals(id))
                .toArriveAndVerify(e -> assertThat(e).isEqualTo(new InvitationResent(id, org, owner, 2)));
        invites.revoke(owner, org, id);
        invites.revoke(owner, org, id);
        assertThat(events.ofType(InvitationRevoked.class)).containsExactly(new InvitationRevoked(id, org, owner));
    }

    @Test
    void ownNames(Scenario scenario, PublishedEvents events) {
        seed();
        var changes = new comms.organizations.internal.membership.NameChanges("new.name", "New Name");
        scenario.stimulate(() -> memberships.updateOwnNames(owner, MembershipRows.workspace(org), changes))
                .andWaitForEventOfType(MemberNamesChanged.class)
                .toArriveAndVerify(
                        e -> assertThat(e).isEqualTo(new MemberNamesChanged(MembershipRows.workspace(org), owner)));
        memberships.updateOwnNames(owner, MembershipRows.workspace(org), changes);
        assertThatThrownBy(() -> memberships.updateOwnNames(member, MembershipRows.workspace(org), changes))
                .hasMessage("HANDLE_TAKEN");
        assertThat(events.ofType(MemberNamesChanged.class))
                .containsExactly(new MemberNamesChanged(MembershipRows.workspace(org), owner));
    }

    @Test
    void exitEndsOnlyActiveWorkspacesInOneTransaction(PublishedEvents events) {
        seed();
        var first = MembershipRows.workspace(org);
        var second = spaces.create(owner, org, "More", null, null);
        var third = spaces.create(owner, org, "Other", null, null);
        spaces.add(owner, second, member, MemberRole.MEMBER);
        spaces.add(owner, third, member, MemberRole.ADMIN);
        spaces.leave(member, third);
        memberships.remove(owner, first, member);
        assertThat(events.ofType(MemberRemoved.class))
                .containsExactlyInAnyOrder(
                        new MemberRemoved(third, member, RemovalReason.LEFT),
                        new MemberRemoved(first, member, RemovalReason.REMOVED_FROM_ORGANIZATION),
                        new MemberRemoved(second, member, RemovalReason.REMOVED_FROM_ORGANIZATION));
        assertThat(jdbc.sql(
                                "select jsonb_array_elements_text(details->'workspaceIds') from iam.security_audit_log where org_id=? and workspace_id is null and target_id=? and action='MEMBER_REMOVED'")
                        .params(org.value(), member.value())
                        .query(String.class)
                        .list())
                .containsExactlyInAnyOrder(
                        first.value().toString(), second.value().toString());
    }
}
