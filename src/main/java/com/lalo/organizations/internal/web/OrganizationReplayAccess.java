package com.lalo.organizations.internal.web;

import com.lalo.identity.AccessPolicy;
import com.lalo.identity.Permission;
import com.lalo.shared.OrgId;
import com.lalo.shared.ReplayAccess;
import com.lalo.shared.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
class OrganizationReplayAccess implements ReplayAccess {
    private final AccessPolicy access;

    OrganizationReplayAccess(AccessPolicy access) {
        this.access = access;
    }

    private static final Pattern LOCATION = Pattern.compile("/v1/orgs/([0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12})");

    @Override
    public void check(HttpServletRequest request, int status, @Nullable String location, byte[] body) {
        if (status == 400 && location == null) return; // cached validation failure
        if (status != 201 || location == null) throw new IllegalStateException("Missing creation location");
        var match = LOCATION.matcher(location);
        if (!match.matches()) throw new IllegalStateException("Unexpected location");
        var caller = ((UserPrincipal) request.getUserPrincipal()).userId();
        access.check(caller, new OrgId(UUID.fromString(match.group(1))), Permission.ORG_READ);
    }
}
