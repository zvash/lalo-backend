package com.lalo.organizations.events;

import com.lalo.shared.*;
import java.util.*;

/** One per new invitation. Notifications sends send number 1 (Q2). IDs only: no address, no token. */
public record InvitationCreated(UUID invitationId, OrgId orgId, UserId inviterId) {
    public InvitationCreated {
        Objects.requireNonNull(invitationId);
        Objects.requireNonNull(orgId);
        Objects.requireNonNull(inviterId);
    }
}
