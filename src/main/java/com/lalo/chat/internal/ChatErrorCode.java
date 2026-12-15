package com.lalo.chat.internal;

import com.lalo.shared.ErrorCode;

public enum ChatErrorCode implements ErrorCode {
    MESSAGE_NOT_FOUND(404, "We could not find this message."),
    MESSAGE_DELETED(409, "This message was deleted."),
    CONVERSATION_NOT_FOUND(404, "We could not find this conversation."),
    PARTICIPANT_NOT_ACTIVE(409, "This person is no longer a member of this organization."),
    NOT_ACTIVE_MEMBERS(422, "Some people are not active members of this organization.");
    private final int httpStatus;
    private final String title;

    ChatErrorCode(int httpStatus, String title) {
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
