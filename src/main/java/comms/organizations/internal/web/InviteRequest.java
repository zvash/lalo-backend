package comms.organizations.internal.web;

import comms.organizations.internal.invitation.InvitationRole;
import jakarta.validation.constraints.*;
import java.util.List;

record InviteRequest(
        @NotNull @Size(min = 1, max = 50) List<@NotNull String> emails,
        @NotNull InvitationRole role) {
    @Override
    public String toString() {
        return "InviteRequest[redacted]";
    }
}
