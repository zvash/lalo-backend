package com.lalo.identity.internal;

import com.lalo.shared.ErrorCode;

public enum IdentityErrorCode implements ErrorCode {
    EMAIL_NOT_VERIFIED;

    @Override
    public String code() {
        return name();
    }

    @Override
    public int httpStatus() {
        return 403;
    }

    @Override
    public String title() {
        return "Verify your email address first.";
    }
}
