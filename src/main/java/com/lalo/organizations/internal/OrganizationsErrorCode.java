package com.lalo.organizations.internal;

import com.lalo.shared.ErrorCode;

public enum OrganizationsErrorCode implements ErrorCode {
    PROFILE_EMAIL_CONFLICT(409, "We could not set up your profile. Contact support."),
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
