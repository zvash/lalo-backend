package com.lalo.organizations;

import java.net.URI;
import java.time.Instant;

public record InvitationLink(
        URI url, String recipient, String organizationName, String inviterName, Instant expiresAt) {
    @Override
    public String toString() {
        return "InvitationLink[url=<redacted>, recipient=<redacted>, expiresAt=" + expiresAt + "]";
    }
}
