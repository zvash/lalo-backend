package fixture.identity;

import comms.identity.OrgPermission;
import comms.identity.Permission;
import comms.identity.WorkspacePermission;
import comms.identity.spi.MembershipStatus;
import comms.identity.spi.OrganizationRole;
import comms.shared.OrgId;
import comms.shared.UserId;
import fixture.organizations.MembershipRows;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.params.provider.Arguments;

/** Independent expectations from PRD section 8 and ORG-07. */
public final class PermissionMatrix {
    private PermissionMatrix() {}

    public record Row(String action, Permission permission, boolean admin, boolean member) {
        public boolean grants(OrganizationRole role) {
            return switch (role) {
                case OWNER -> true;
                case ADMIN -> admin;
                case MEMBER -> member;
            };
        }
    }

    public static List<Row> rows() {
        return List.of(
                new Row("Read organization name", OrgPermission.ORG_READ, true, true),
                new Row("Read member list", WorkspacePermission.WORKSPACE_READ, true, true),
                new Row("Change organization name and description", OrgPermission.ORG_UPDATE, true, false),
                new Row("Change organization slug", OrgPermission.ORG_UPDATE_SLUG, false, false),
                new Row("Delete organization", OrgPermission.ORG_DELETE, false, false),
                new Row("Invite a Member", OrgPermission.MEMBER_INVITE, true, false),
                new Row("Invite an Admin", OrgPermission.ADMIN_INVITE, false, false),
                new Row("Revoke or resend an invitation", OrgPermission.INVITATION_MANAGE, true, false),
                new Row("Add a member directly (verified domain)", OrgPermission.MEMBER_ADD_DIRECT, true, false),
                new Row("Change a role (Member ↔ Admin)", WorkspacePermission.ROLE_CHANGE, false, false),
                new Row("Make a member an Owner", WorkspacePermission.ROLE_CHANGE, false, false),
                new Row("Remove a Member", WorkspacePermission.MEMBER_REMOVE, true, false),
                new Row("Remove an Admin or an Owner", WorkspacePermission.ADMIN_REMOVE, false, false),
                new Row("Change own names", WorkspacePermission.OWN_NAMES_UPDATE, true, true),
                new Row("Leave the workspace", WorkspacePermission.WORKSPACE_LEAVE, true, true),
                new Row("Read the security audit log", OrgPermission.AUDIT_READ, true, false),
                new Row("Start a DM, create a group and send messages", WorkspacePermission.CHAT_USE, true, true),
                new Row("Edit or delete a message", WorkspacePermission.CHAT_USE, true, true),
                new Row("Read messages of a DM", WorkspacePermission.CHAT_USE, true, true),
                new Row("Read messages of a group", WorkspacePermission.CHAT_USE, true, true),
                new Row("Search members", WorkspacePermission.SEARCH_USE, true, true),
                new Row("Search messages", WorkspacePermission.SEARCH_USE, true, true),
                new Row("Read member details", WorkspacePermission.MEMBER_DETAILS_READ, true, false));
    }

    public enum Caller {
        OWNER,
        ADMIN,
        MEMBER,
        LEFT,
        REMOVED,
        NEVER_JOINED,
        UNKNOWN;

        public void setup(MembershipRows memberships, OrgId org, UserId user) {
            switch (this) {
                case OWNER, ADMIN, MEMBER ->
                    memberships.put(org, user, OrganizationRole.valueOf(name()), MembershipStatus.ACTIVE);
                case LEFT, REMOVED ->
                    memberships.put(org, user, OrganizationRole.OWNER, MembershipStatus.valueOf(name()));
                case NEVER_JOINED ->
                    memberships.put(
                            org, new UserId(UUID.randomUUID()), OrganizationRole.OWNER, MembershipStatus.ACTIVE);
                case UNKNOWN -> {}
            }
        }

        public String expected(Permission permission) {
            return switch (this) {
                case LEFT, REMOVED -> "NOT_A_MEMBER";
                case NEVER_JOINED, UNKNOWN -> "ORGANIZATION_NOT_FOUND";
                default ->
                    rows().stream()
                                    .filter(r -> r.permission() == permission)
                                    .findFirst()
                                    .orElseThrow()
                                    .grants(OrganizationRole.valueOf(name()))
                            ? "OK"
                            : "FORBIDDEN";
            };
        }
    }

    public static Permission[] permissions() {
        return Stream.concat(Arrays.stream(OrgPermission.values()), Arrays.stream(WorkspacePermission.values()))
                .toArray(Permission[]::new);
    }

    public static Stream<Arguments> cases() {
        return Arrays.stream(Caller.values())
                .flatMap(c -> Arrays.stream(fixture.identity.PermissionMatrix.permissions())
                        .map(p -> Arguments.of(c, p)));
    }
}
