package com.lalo.shared;

/** Errors shared across modules (TRD 9.5). Each module owns its domain-specific codes. */
public enum CommonErrorCode implements ErrorCode {
    VALIDATION_FAILED(400, "Some of the data is not valid."),
    UNAUTHENTICATED(401, "Sign in to continue."),
    FORBIDDEN(403, "You cannot do this."),
    NOT_FOUND(404, "We could not find this."),
    METHOD_NOT_ALLOWED(405, "You cannot use this method here."),
    NOT_ACCEPTABLE(406, "We cannot send the response in this format."),
    CANNOT_REMOVE_SELF(409, "Use leave to remove yourself."),
    IDEMPOTENCY_KEY_IN_USE(409, "A request with this key is still running."),
    PAYLOAD_TOO_LARGE(413, "The request is too large."),
    UNSUPPORTED_MEDIA_TYPE(415, "Use JSON for the request body."),
    IDEMPOTENCY_KEY_REUSED(422, "This key was already used for a different request."),
    RATE_LIMITED(429, "Too many requests. Wait and try again."),
    INTERNAL_ERROR(500, "Something went wrong on our side.");

    private final int httpStatus;
    private final String title;

    CommonErrorCode(int httpStatus, String title) {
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
