package com.lalo.search.internal;

import com.lalo.shared.ErrorCode;

public enum SearchErrorCode implements ErrorCode {
    SEARCH_UNAVAILABLE(503, "Search is not available right now. Try again later.");

    private final int httpStatus;
    private final String title;

    SearchErrorCode(int httpStatus, String title) {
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
