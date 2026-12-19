package com.lalo.organizations.events;

import com.lalo.shared.*;

public record MemberNamesChanged(OrgId orgId, UserId userId) {}
