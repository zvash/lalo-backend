package com.lalo.organizations.internal.web;

record InvitationPreviewResponse(String organizationName, String inviterName, java.time.Instant expiresAt) {
    @Override
    public String toString() {
        return "InvitationPreviewResponse[redacted]";
    }
}
