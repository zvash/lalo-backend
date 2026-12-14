package com.lalo.organizations.events;

import com.lalo.shared.*;
import java.util.*;

public record InvitationResent(UUID invitationId, OrgId orgId, UserId actorId, int sendNumber) {
    public InvitationResent {
        Objects.requireNonNull(invitationId);
        Objects.requireNonNull(orgId);
        Objects.requireNonNull(actorId);
        if (sendNumber < 2 || sendNumber > 5) throw new IllegalArgumentException();
    }
}
