package com.lalo.identity.internal.access;

import com.lalo.identity.AccessPolicy;
import com.lalo.identity.Permission;
import com.lalo.identity.internal.IdentityErrorCode;
import com.lalo.identity.spi.MembershipProvider;
import com.lalo.identity.spi.MembershipStatus;
import com.lalo.shared.ApiException;
import com.lalo.shared.CommonErrorCode;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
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
            provider = (org, user) -> Optional.empty();
        } else provider = beans.getFirst();
    }

    @Override
    public boolean allows(UserId userId, OrgId orgId, Permission permission) {
        var membership = provider.find(orgId, userId)
                .orElseThrow(() -> new ApiException(IdentityErrorCode.ORGANIZATION_NOT_FOUND));
        if (membership.status() != MembershipStatus.ACTIVE) throw new ApiException(IdentityErrorCode.NOT_A_MEMBER);
        return RolePermissions.grants(membership.role(), permission);
    }

    @Override
    public void check(UserId userId, OrgId orgId, Permission permission) {
        if (!allows(userId, orgId, permission)) throw new ApiException(CommonErrorCode.FORBIDDEN);
    }
}
