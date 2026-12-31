package comms.organizations.internal.web;

@io.swagger.v3.oas.annotations.media.Schema(requiredProperties = {"expiresAt", "inviterName", "organizationName"})
record InvitationPreviewResponse(String organizationName, String inviterName, java.time.Instant expiresAt) {
    @Override
    public String toString() {
        return "InvitationPreviewResponse[redacted]";
    }
}
