package comms.organizations;

import static comms.identity.spi.MembershipStatus.ACTIVE;
import static comms.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.*;

import comms.identity.*;
import comms.organizations.events.MemberRole;
import comms.organizations.internal.membership.*;
import comms.shared.*;
import fixture.identity.AccessWebTest;
import fixture.organizations.MembershipRows;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;

@AccessWebTest
class WorkspaceServiceIT {
    @Autowired
    WorkspaceService spaces;

    @Autowired
    MembershipRows rows;

    @Autowired
    MemberDirectory directory;

    @Autowired
    MemberQueries queries;

    @Autowired
    AccessPolicy access;

    @Autowired
    OrganizationMemberService members;

    final OrgId org = new OrgId(UUID.randomUUID());
    final UserId owner = new UserId(UUID.randomUUID()), user = new UserId(UUID.randomUUID());

    @BeforeEach
    void setup() {
        rows.put(org, owner, OWNER, ACTIVE);
        rows.put(org, user, MEMBER, ACTIVE);
    }

    @Test
    void independentRolesAndNames() {
        var first = MembershipRows.workspace(org);
        var second = spaces.create(owner, org, "More People", null, "mine");
        assertThat(second).isNotEqualTo(first);
        assertThatThrownBy(() -> spaces.create(owner, org, "MORE PEOPLE", null, null))
                .hasMessage("WORKSPACE_NAME_TAKEN");
        assertThatThrownBy(() -> spaces.create(user, org, "New", null, null)).hasMessage("FORBIDDEN");
        assertThat(directory.isActiveMember(second, user)).isFalse();
        assertThatThrownBy(() -> spaces.join(user, second, null)).hasMessage("FORBIDDEN");
        assertThat(spaces.add(owner, second, user, MemberRole.MEMBER)).isTrue();
        spaces.updateOwnNames(user, second, new NameChanges("another", "Other", "Workspace name"));
        assertThat(directory.memberNames(first, List.of(user)).get(user).username())
                .isNotEqualTo("another");
        spaces.changeRole(owner, second, user, MemberRole.ADMIN);
        assertThat(access.allows(user, first, WorkspacePermission.MEMBER_DETAILS_READ))
                .isFalse();
        assertThat(access.allows(user, second, WorkspacePermission.MEMBER_DETAILS_READ))
                .isTrue();
        assertThat(access.allows(user, org, OrgPermission.ORG_UPDATE)).isFalse();
        spaces.change(user, second, "Next name", null);
        assertThat(queries.workspaces(user))
                .filteredOn(w -> w.workspaceId().equals(second.value()))
                .singleElement()
                .satisfies(w -> {
                    assertThat(w.name()).isEqualTo("Next name");
                    assertThat(w.fullName()).isEqualTo("Workspace name");
                    assertThat(w.slug()).isEqualTo("more-people");
                    assertThat(w.orgId()).isEqualTo(org.value());
                    assertThat(w.organizationRole()).isEqualTo(MemberRole.MEMBER);
                    assertThat(w.role()).isEqualTo(MemberRole.ADMIN);
                });
        spaces.remove(owner, second, user);
        assertThat(directory.activeWorkspaces(user)).containsExactly(first);
        spaces.leave(user, first);
        assertThat(directory.activeWorkspaces(user)).isEmpty();
        assertThat(access.allows(user, org, OrgPermission.ORG_READ)).isTrue();
        assertThatThrownBy(() -> members.leave(owner, org)).hasMessage("LAST_OWNER");
    }

    @Test
    void adminWithoutContentAccessCanJoinAndKeepsNames() {
        var ws = spaces.create(owner, org, "Billing", null, "stored");
        spaces.leave(owner, ws);
        assertThat(access.allows(owner, ws, WorkspacePermission.MEMBER_DETAILS_READ))
                .isTrue();
        assertThatThrownBy(() -> access.check(owner, ws, WorkspacePermission.CHAT_USE))
                .hasMessage("NOT_A_MEMBER");
        assertThat(spaces.join(owner, ws, "different")).isTrue();
        assertThat(spaces.join(owner, ws, null)).isFalse();
        var row = directory.findActive(ws, owner).orElseThrow();
        assertThat(row.username()).isEqualTo("stored");
        assertThat(row.role()).isEqualTo(MemberRole.MEMBER);
        assertThat(rows.jdbc()
                        .sql(
                                "select count(*) from iam.security_audit_log where org_id=? and workspace_id=? and action='WORKSPACE_JOINED_BY_ADMIN'")
                        .params(org.value(), ws.value())
                        .query(Long.class)
                        .single())
                .isOne();
    }

    @org.springframework.transaction.annotation.Transactional
    @Test
    void inactiveParentAlwaysBlocksAnActiveChild() {
        var ws = MembershipRows.workspace(org);
        rows.jdbc()
                .sql("update org.organization_member set status='REMOVED',ended_at=now() where org_id=? and user_id=?")
                .params(org.value(), user.value())
                .update();
        assertThat(directory.isActiveMember(ws, user)).isFalse();
        assertThat(directory.activeMembersSince(ws, List.of(user))).isEmpty();
        assertThat(directory.activeWorkspaces(user)).isEmpty();
        assertThat(queries.workspaces(user)).isEmpty();
        assertThatThrownBy(() -> access.check(user, ws, WorkspacePermission.SEARCH_USE))
                .hasMessage("NOT_A_MEMBER");
    }
}
