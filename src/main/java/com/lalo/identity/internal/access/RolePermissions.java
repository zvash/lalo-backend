package com.lalo.identity.internal.access;

import static com.lalo.identity.Permission.ADMIN_INVITE;
import static com.lalo.identity.Permission.ADMIN_REMOVE;
import static com.lalo.identity.Permission.AUDIT_READ;
import static com.lalo.identity.Permission.CHAT_USE;
import static com.lalo.identity.Permission.INVITATION_MANAGE;
import static com.lalo.identity.Permission.MEMBER_ADD_DIRECT;
import static com.lalo.identity.Permission.MEMBER_DETAILS_READ;
import static com.lalo.identity.Permission.MEMBER_INVITE;
import static com.lalo.identity.Permission.MEMBER_REMOVE;
import static com.lalo.identity.Permission.ORG_DELETE;
import static com.lalo.identity.Permission.ORG_LEAVE;
import static com.lalo.identity.Permission.ORG_READ;
import static com.lalo.identity.Permission.ORG_UPDATE;
import static com.lalo.identity.Permission.ORG_UPDATE_SLUG;
import static com.lalo.identity.Permission.ROLE_CHANGE;
import static com.lalo.identity.Permission.SEARCH_USE;
import static com.lalo.identity.spi.OrganizationRole.ADMIN;
import static com.lalo.identity.spi.OrganizationRole.MEMBER;
import static com.lalo.identity.spi.OrganizationRole.OWNER;

import com.lalo.identity.Permission;
import com.lalo.identity.spi.OrganizationRole;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

public final class RolePermissions {
    // Explicit sets, also for Owner: a new permission needs a deliberate grant and a PRD row in section 8.
    private static final Map<OrganizationRole, Set<Permission>> GRANTS = Map.of(
            OWNER,
                    Collections.unmodifiableSet(EnumSet.of(
                            ORG_READ,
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
                            Permission.OWN_NAMES_UPDATE,
                            ORG_LEAVE,
                            AUDIT_READ,
                            CHAT_USE,
                            SEARCH_USE)),
            ADMIN,
                    Collections.unmodifiableSet(EnumSet.of(
                            ORG_READ,
                            ORG_UPDATE,
                            MEMBER_INVITE,
                            INVITATION_MANAGE,
                            MEMBER_ADD_DIRECT,
                            MEMBER_DETAILS_READ,
                            MEMBER_REMOVE,
                            Permission.OWN_NAMES_UPDATE,
                            ORG_LEAVE,
                            AUDIT_READ,
                            CHAT_USE,
                            SEARCH_USE)),
            MEMBER,
                    Collections.unmodifiableSet(
                            EnumSet.of(ORG_READ, Permission.OWN_NAMES_UPDATE, ORG_LEAVE, CHAT_USE, SEARCH_USE)));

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
