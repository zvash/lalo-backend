package com.lalo.organizations.internal.web;

import com.lalo.identity.*;
import com.lalo.shared.*;
import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.web.servlet.HandlerMapping;
import tools.jackson.databind.ObjectMapper;

@org.springframework.stereotype.Component
record InvitationReplayAccess(
        AccessPolicy access, ObjectMapper mapper, com.lalo.organizations.internal.invitation.InvitationQueries queries)
        implements ReplayAccess {
    @Override
    public void check(HttpServletRequest request, int status, @Nullable String location, byte[] body) {
        if (status == 400) return;
        if (status != 200) throw new IllegalStateException();
        var vars = (Map<?, ?>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        var org = new OrgId(UUID.fromString((String) vars.get("orgId")));
        var caller = ((UserPrincipal) request.getUserPrincipal()).userId();
        var cached = mapper.readTree(body);
        var role = cached.path("role").asString();
        if (vars.containsKey("id")) {
            access.check(caller, org, Permission.INVITATION_MANAGE);
            var id = InvitationController.parseId((String) vars.get("id"));
            if (!id.toString().equals(cached.path("id").asString())
                    || !queries.offeredRole(org, id).name().equals(role)) throw new IllegalStateException();
        } else access.check(caller, org, Permission.MEMBER_INVITE);
        switch (role) {
            case "ADMIN" -> access.check(caller, org, Permission.ADMIN_INVITE);
            case "MEMBER" -> {}
            default -> throw new IllegalStateException();
        }
    }
}
