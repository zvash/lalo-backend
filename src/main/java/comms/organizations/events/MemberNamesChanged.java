package comms.organizations.events;

import comms.shared.*;

public record MemberNamesChanged(WorkspaceId workspaceId, UserId userId) {}
