package com.lalo.realtime.internal;

import com.lalo.shared.ErrorCode;

public enum RealtimeErrorCode implements ErrorCode {
    REALTIME_UNAVAILABLE;

    @Override
    public String code() {
        return name();
    }

    @Override
    public int httpStatus() {
        return 503;
    }

    @Override
    public String title() {
        return "Real-time updates are not available right now. Try again later.";
    }
}
