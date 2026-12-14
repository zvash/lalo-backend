package com.lalo.organizations.internal.web;

import com.lalo.organizations.events.MemberRole;

record ChangeRoleRequest(
        @jakarta.validation.constraints.NotNull MemberRole role) {}
