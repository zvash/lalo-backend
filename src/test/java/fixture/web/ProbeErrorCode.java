package fixture.web;

import com.lalo.shared.ErrorCode;

enum ProbeErrorCode implements ErrorCode {
    ORGANIZATION_NOT_FOUND(404, "We could not find this organization."),
    NOT_A_MEMBER(403, "You are no longer a member of this organization."),
    CONVERSATION_NOT_FOUND(404, "We could not find this conversation."),
    NOT_ACTIVE_MEMBERS(422, "Some people are not active members of this organization.");

    private final int httpStatus;
    private final String title;

    ProbeErrorCode(int httpStatus, String title) {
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
