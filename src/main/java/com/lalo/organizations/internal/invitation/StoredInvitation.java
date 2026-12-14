package com.lalo.organizations.internal.invitation;

import java.time.Instant;

public record StoredInvitation(InvitationRole role, InvitationStatus status, int sendNumber, Instant lastSentAt) {}
