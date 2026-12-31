package comms.identity.internal.access;

import static comms.identity.OrgPermission.*;
import static comms.identity.WorkspacePermission.*;
import static comms.identity.spi.OrganizationRole.ADMIN;
import static comms.identity.spi.OrganizationRole.MEMBER;
import static comms.identity.spi.OrganizationRole.OWNER;

import comms.identity.Permission;
import comms.identity.spi.OrganizationRole;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

public final class RolePermissions {
    // Explicit sets, also for Owner: a new permission needs a deliberate grant and a PRD row in section 8.
    private static final Map<OrganizationRole, Set<Permission>> GRANTS = Map.of(
            OWNER,
                    Set.of(
                            ORG_READ,
                            WORKSPACE_READ,
                            ORG_UPDATE,
                            ORG_UPDATE_SLUG,
                            ORG_DELETE,
                            MEMBER_INVITE,
                            ADMIN_INVITE,
                            INVITATION_MANAGE,
                            MEMBER_ADD_DIRECT,
                            MEMBER_DETAILS_READ,
                            ROLE_CHANGE,
                            MEMBER_REMOVE,
                            ADMIN_REMOVE,
                            OWN_NAMES_UPDATE,
                            WORKSPACE_LEAVE,
                            AUDIT_READ,
                            CHAT_USE,
                            SEARCH_USE),
            ADMIN,
                    Set.of(
                            ORG_READ,
                            WORKSPACE_READ,
                            ORG_UPDATE,
                            MEMBER_INVITE,
                            INVITATION_MANAGE,
                            MEMBER_ADD_DIRECT,
                            MEMBER_DETAILS_READ,
                            MEMBER_REMOVE,
                            OWN_NAMES_UPDATE,
                            WORKSPACE_LEAVE,
                            AUDIT_READ,
                            CHAT_USE,
                            SEARCH_USE),
            MEMBER, Set.of(ORG_READ, WORKSPACE_READ, OWN_NAMES_UPDATE, WORKSPACE_LEAVE, CHAT_USE, SEARCH_USE));

    private RolePermissions() {}

    static boolean grants(OrganizationRole role, Permission permission) {
        return GRANTS.get(role).contains(permission);
    }

    public static Set<OrganizationRole> rolesWith(Permission permission) {
        var roles = EnumSet.noneOf(OrganizationRole.class);
        for (var role : OrganizationRole.values()) if (grants(role, permission)) roles.add(role);
        return Collections.unmodifiableSet(roles);
    }
}
