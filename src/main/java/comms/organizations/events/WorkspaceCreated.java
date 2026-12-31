package comms.organizations.events;

import comms.shared.UserId;
import comms.shared.WorkspaceId;

public record WorkspaceCreated(WorkspaceId workspaceId, UserId creator) {}
