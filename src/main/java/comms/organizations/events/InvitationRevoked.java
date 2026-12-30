package comms.organizations.events;

import comms.shared.*;
import java.util.*;

public record InvitationRevoked(UUID invitationId, OrgId orgId, UserId actorId) {
    public InvitationRevoked {
        Objects.requireNonNull(invitationId);
        Objects.requireNonNull(orgId);
        Objects.requireNonNull(actorId);
    }
}
