package com.lalo.organizations.internal;

import com.lalo.shared.ErrorCode;

public enum OrganizationsErrorCode implements ErrorCode {
    PROFILE_EMAIL_CONFLICT;

    @Override
    public String code() {
        return name();
    }

    @Override
    public int httpStatus() {
        return 409;
    }

    @Override
    public String title() {
        return "We could not set up your profile. Contact support.";
    }
}
