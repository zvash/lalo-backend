package comms.organizations.internal.web;

import comms.organizations.events.MemberRole;

record ChangeRoleRequest(
        @jakarta.validation.constraints.NotNull MemberRole role) {}
