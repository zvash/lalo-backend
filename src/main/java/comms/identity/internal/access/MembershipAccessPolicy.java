package comms.identity.internal.access;

import comms.identity.AccessPolicy;
import comms.identity.OrgPermission;
import comms.identity.Permission;
import comms.identity.WorkspacePermission;
import comms.identity.internal.IdentityErrorCode;
import comms.identity.spi.MembershipProvider;
import comms.identity.spi.MembershipStatus;
import comms.shared.ApiException;
import comms.shared.CommonErrorCode;
import comms.shared.OrgId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.util.Optional;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

@Service
class MembershipAccessPolicy implements AccessPolicy {
    private final MembershipProvider provider;

    MembershipAccessPolicy(ObjectProvider<MembershipProvider> providers) {
        var beans = providers.stream().toList();
        if (beans.size() > 1) throw new IllegalStateException("Multiple membership providers");
        if (beans.isEmpty()) {
            LoggerFactory.getLogger(getClass())
                    .info("No membership provider is configured. All organizations are hidden.");
            provider = new MembershipProvider() {
                public Optional<Membership> findOrganization(OrgId org, UserId user) {
                    return Optional.empty();
                }

                public Optional<Membership> findWorkspace(WorkspaceId workspace, UserId user) {
                    return Optional.empty();
                }
            };
        } else provider = beans.getFirst();
    }

    @Override
    public boolean allows(UserId userId, OrgId orgId, OrgPermission permission) {
        return grants(provider.findOrganization(orgId, userId), permission);
    }

    @Override
    public boolean allows(UserId user, WorkspaceId workspace, WorkspacePermission permission) {
        var row = provider.findWorkspace(workspace, user)
                .orElseThrow(() -> new ApiException(IdentityErrorCode.ORGANIZATION_NOT_FOUND));
        if (row.status() != MembershipStatus.ACTIVE) throw new ApiException(IdentityErrorCode.NOT_A_MEMBER);
        boolean management =
                switch (permission) {
                    case MEMBER_DETAILS_READ, ROLE_CHANGE, MEMBER_REMOVE, ADMIN_REMOVE -> true;
                    default -> false;
                };
        if (management && row.role() != comms.identity.spi.OrganizationRole.MEMBER)
            return RolePermissions.grants(row.role(), permission);
        if (row.workspaceStatus() == null) throw new ApiException(IdentityErrorCode.ORGANIZATION_NOT_FOUND);
        if (row.workspaceStatus() != MembershipStatus.ACTIVE) throw new ApiException(IdentityErrorCode.NOT_A_MEMBER);
        return RolePermissions.grants(row.workspaceRole(), permission);
    }

    @Override
    public void check(UserId user, WorkspaceId workspace, WorkspacePermission permission) {
        if (!allows(user, workspace, permission)) throw new ApiException(CommonErrorCode.FORBIDDEN);
    }

    private boolean grants(Optional<MembershipProvider.Membership> found, Permission permission) {
        var membership = found.orElseThrow(() -> new ApiException(IdentityErrorCode.ORGANIZATION_NOT_FOUND));
        if (membership.status() != MembershipStatus.ACTIVE) throw new ApiException(IdentityErrorCode.NOT_A_MEMBER);
        return RolePermissions.grants(membership.role(), permission);
    }

    @Override
    public void check(UserId userId, OrgId orgId, OrgPermission permission) {
        if (!allows(userId, orgId, permission)) throw new ApiException(CommonErrorCode.FORBIDDEN);
    }
}
