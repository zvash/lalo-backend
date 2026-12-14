package com.lalo.organizations.internal.web;

import com.lalo.identity.*;
import com.lalo.shared.*;
import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.web.servlet.HandlerMapping;
import tools.jackson.databind.ObjectMapper;

@org.springframework.stereotype.Component
record InvitationReplayAccess(AccessPolicy access, ObjectMapper mapper) implements ReplayAccess {
    @Override
    public void check(HttpServletRequest request, int status, @Nullable String location, byte[] body) {
        if (status == 400) return;
        if (status != 200) throw new IllegalStateException();
        var vars = (Map<?, ?>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        var org = new OrgId(UUID.fromString((String) vars.get("orgId")));
        var caller = ((UserPrincipal) request.getUserPrincipal()).userId();
        access.check(caller, org, Permission.MEMBER_INVITE);
        switch (mapper.readTree(body).path("role").asString()) {
            case "ADMIN" -> access.check(caller, org, Permission.ADMIN_INVITE);
            case "MEMBER" -> {}
            default -> throw new IllegalStateException();
        }
    }
}
