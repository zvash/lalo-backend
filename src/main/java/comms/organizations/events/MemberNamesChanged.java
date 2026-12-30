package comms.organizations.events;

import comms.shared.*;

public record MemberNamesChanged(OrgId orgId, UserId userId) {}
