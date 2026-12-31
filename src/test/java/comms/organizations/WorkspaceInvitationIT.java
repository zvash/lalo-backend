package comms.organizations;

import static comms.organizations.internal.invitation.InvitationRole.*;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

import comms.identity.*;
import comms.identity.spi.*;
import comms.organizations.events.MemberRole;
import comms.organizations.internal.invitation.*;
import comms.organizations.internal.membership.WorkspaceService;
import comms.shared.*;
import fixture.identity.AccessWebTest;
import fixture.organizations.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

@AccessWebTest
@Import(InvitationRows.class)
class WorkspaceInvitationIT {
    @Autowired
    MembershipRows rows;

    @Autowired
    InvitationRows offers;

    @Autowired
    InvitationService invitations;

    @Autowired
    WorkspaceService spaces;

    @Autowired
    MemberDirectory directory;

    final OrgId org = new OrgId(UUID.randomUUID());
    final WorkspaceId first = MembershipRows.workspace(org);
    final UserId owner = new UserId(UUID.randomUUID()), guest = new UserId(UUID.randomUUID());
    final String email = guest.value() + "@fixture.test";
    final CurrentUser me = new CurrentUser(guest, email);
    WorkspaceId second;

    @BeforeEach
    void setup() {
        rows.put(org, owner, OrganizationRole.OWNER, MembershipStatus.ACTIVE);
        rows.profile(guest);
        second = spaces.create(owner, org, "More", null, "taken");
    }

    @Autowired
    fixture.mail.ControlledMailSender sender;

    String delivered(UUID id) {
        await().until(() -> sender.text(email) != null && offers.hash(id) != null);
        return fixture.mail.Mailbox.tokenIn(sender.text(email));
    }

    UUID invite() {
        var admin = new WorkspaceOffer(second, ADMIN);
        var offer = invitations
                .invite(owner, org, List.of(email), MEMBER, List.of(admin, new WorkspaceOffer(first, MEMBER), admin))
                .getFirst();
        assertThat(offer.result()).isEqualTo(InviteItem.Result.INVITED);
        return offer.invitationId();
    }

    @Test
    void allOrNothing() {
        var id = invite();
        var token = delivered(id);
        assertThatThrownBy(() -> invitations.accept(me, token, "taken"))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getMessage()).isEqualTo("HANDLE_TAKEN");
                    assertThat(e.properties()).containsEntry("workspaceId", second.value());
                });
        assertThat(offers.status(id)).isEqualTo("PENDING");
        assertThat(directory.activeWorkspaces(guest)).isEmpty();
        assertThat(invitations.accept(me, token, "free").role()).isEqualTo(MemberRole.MEMBER);
        assertThat(directory.activeWorkspaces(guest)).containsExactlyInAnyOrder(first, second);
        assertThat(directory.findActive(second, guest).orElseThrow().role()).isEqualTo(MemberRole.ADMIN);
        assertThat(directory.findActive(first, guest).orElseThrow().username()).isEqualTo("free");
    }

    @Test
    void existingMemberKeepsRoles() {
        rows.put(org, guest, OrganizationRole.ADMIN, MembershipStatus.ACTIVE);
        var id = invite();
        var token = delivered(id);
        assertThat(invitations.accept(me, token, null).role()).isEqualTo(MemberRole.ADMIN);
        assertThat(directory.findActive(first, guest).orElseThrow().role()).isEqualTo(MemberRole.ADMIN);
        assertThat(directory.activeWorkspaces(guest)).hasSize(2);
    }

    @Test
    void rejectForeignWorkspace() {
        var other = new OrgId(UUID.randomUUID());
        rows.put(other, owner, OrganizationRole.OWNER, MembershipStatus.ACTIVE);
        assertThatThrownBy(() -> invitations.invite(
                        owner,
                        org,
                        List.of(email),
                        MEMBER,
                        List.of(new WorkspaceOffer(MembershipRows.workspace(other), MEMBER))))
                .hasMessage("WORKSPACE_NOT_FOUND");
    }

    @Test
    void deletedTargets() {
        var id = invite();
        var token = delivered(id);
        rows.jdbc()
                .sql("update org.workspace set status='DELETING' where org_id=?")
                .param(org.value())
                .update();
        assertThatThrownBy(() -> invitations.accept(me, token, null)).hasMessage("INVITATION_EXPIRED");
        rows.jdbc()
                .sql("update org.workspace set status='ACTIVE' where id=?")
                .param(first.value())
                .update();
        invitations.accept(me, token, null);
        assertThat(directory.activeWorkspaces(guest)).containsExactly(first);
    }
}
