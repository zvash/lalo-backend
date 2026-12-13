package com.lalo.identity.internal;

import com.lalo.shared.ErrorCode;

public enum IdentityErrorCode implements ErrorCode {
    EMAIL_NOT_VERIFIED(403, "Verify your email address first."),
    ORGANIZATION_NOT_FOUND(404, "We could not find this organization."),
    NOT_A_MEMBER(403, "You are no longer a member of this organization.");

    private final int httpStatus;
    private final String title;

    IdentityErrorCode(int httpStatus, String title) {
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
