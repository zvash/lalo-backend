package comms.chat;

import static org.assertj.core.api.Assertions.*;

import comms.identity.CurrentUser;
import comms.organizations.events.MemberRole;
import comms.organizations.internal.invitation.InvitationService;
import comms.organizations.internal.membership.OrganizationMemberService;
import comms.organizations.internal.membership.WorkspaceService;
import comms.shared.*;
import fixture.organizations.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

@Import(InvitationRows.class)
class ExitRaceIT extends HighQuotaSendFixture {
    @Autowired
    WorkspaceService spaces;

    @Autowired
    OrganizationMemberService members;

    @Autowired
    InvitationRows offers;

    @Autowired
    InvitationService invitations;

    @Test
    @Timeout(75)
    void sendsAddsAdminJoinsAcceptsAndExits() throws Exception {
        var parent = MembershipRows.organization(org);
        var second = spaces.create(admin.user, parent, "Second", null, null);
        var email = b.token.substring(5) + "@probe.test";
        var me = new CurrentUser(b.user, email);
        members.changeRole(admin.user, parent, b.user, MemberRole.ADMIN);
        var start = new CyclicBarrier(6);
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var actions = List.<Callable<Boolean>>of(
                    () -> {
                        var response = send(dm, UUID.randomUUID());
                        if (response.getStatusCode().value() == 201) return true;
                        problem(response, 409, "PARTICIPANT_NOT_ACTIVE");
                        return false;
                    },
                    () -> {
                        try {
                            return spaces.add(admin.user, second, b.user, MemberRole.MEMBER);
                        } catch (ApiException e) {
                            assertThat(e).hasMessage("MEMBER_NOT_FOUND");
                            return false;
                        }
                    },
                    () -> {
                        try {
                            return spaces.join(b.user, second, null);
                        } catch (ApiException e) {
                            assertThat(e).hasMessage("NOT_A_MEMBER");
                            return false;
                        }
                    },
                    () -> {
                        var id = offers.create(parent, admin.user, email, "ADMIN");
                        var link = offers.issue(parent, id, 1).orElseThrow();
                        invitations.accept(me, link.url().getFragment(), null);
                        return true;
                    },
                    () -> {
                        try {
                            members.leave(b.user, parent);
                            return true;
                        } catch (ApiException e) {
                            assertThat(e).hasMessage("NOT_A_MEMBER");
                            return false;
                        }
                    },
                    () -> {
                        assertThat(rows.jdbc()
                                        .sql("""
                        select exists(select from org.workspace_member w
                        left join org.organization_member m using(org_id,user_id)
                        where w.org_id=? and w.status='ACTIVE' and m.status is distinct from 'ACTIVE')
                        """)
                                        .param(parent.value())
                                        .query(Boolean.class)
                                        .single())
                                .isFalse();
                        return true;
                    });
            var tasks = actions.stream()
                    .map(action -> pool.submit(() -> {
                        start.await(5, TimeUnit.SECONDS);
                        int successes = 0;
                        while (System.nanoTime() < end) {
                            if (action.call()) successes++;
                            Thread.sleep(15);
                        }
                        return successes;
                    }))
                    .toList();
            // Any unexpected SQL exception, including PostgreSQL 40P01, fails the worker.
            for (var task : tasks) assertThat(task.get(35, TimeUnit.SECONDS)).isPositive();
            actions.getLast().call();
        }
    }
}
