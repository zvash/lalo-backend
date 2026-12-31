package comms.organizations.internal;

import comms.shared.ErrorCode;

public enum OrganizationsErrorCode implements ErrorCode {
    INVITATION_BATCH_TOO_LARGE(422, "Invite fewer people at a time."),
    INVITATION_ALREADY_USED(409, "This invitation was already used."),
    INVITATION_EXPIRED(410, "This invitation has expired."),
    INVITATION_EMAIL_MISMATCH(403, "This invitation is for a different email address."),
    INVITATION_NOT_PENDING(409, "You can only change a pending invitation."),
    INVITATION_SEND_LIMIT(409, "This invitation was sent too many times."),
    INVITATION_NOT_FOUND(404, "We could not find this invitation."),
    PROFILE_EMAIL_CONFLICT(409, "We could not set up your profile. Contact support."),
    WORKSPACE_LIMIT_REACHED(409, "This organization has reached its workspace limit."),
    WORKSPACE_NAME_TAKEN(409, "This workspace name is already in use."),
    WORKSPACE_NOT_FOUND(404, "We could not find this workspace."),
    MEMBER_NOT_FOUND(404, "We could not find this member."),
    LAST_OWNER(409, "An organization needs at least one Owner."),
    MEMBER_LIMIT_REACHED(409, "This organization has reached its member limit."),
    USERNAME_TAKEN(409, "This username is already in use."),
    SLUG_TAKEN(409, "This short name is already in use.");
    private final int httpStatus;
    private final String title;

    OrganizationsErrorCode(int httpStatus, String title) {
        this.httpStatus = httpStatus;
        this.title = title;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public int httpStatus() {
        return httpStatus;
    }

    @Override
    public String title() {
        return title;
    }
}
