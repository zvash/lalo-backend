package com.lalo.organizations.internal.web;

import com.lalo.organizations.events.MemberRole;
import java.util.UUID;

record MyMembershipResponse(UUID orgId, String name, String slug, MemberRole role) {
    @Override
    public String toString() {
        return "MyMembershipResponse[<redacted>]";
    }
}
