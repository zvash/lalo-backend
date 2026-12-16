package com.lalo.shared;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * An expected API failure. Only the code appears in the exception message.
 * The detail and extension properties go to the client and must be safe to disclose.
 */
public class ApiException extends RuntimeException {

    private static final Set<String> RESERVED =
            Set.of("type", "title", "status", "detail", "instance", "code", "traceId");

    private final ErrorCode errorCode;
    private final @Nullable String detail;
    private final Map<String, Object> properties;
    private final @Nullable Duration retryAfter;

    public ApiException(ErrorCode errorCode) {
        this(errorCode, null, Map.of(), null);
    }

    public ApiException(
            ErrorCode errorCode,
            @Nullable String detail,
            Map<String, Object> properties,
            @Nullable Duration retryAfter) {
        super(errorCode.code(), null, false, false);
        this.errorCode = errorCode;
        this.detail = detail;
        this.properties = Map.copyOf(properties);
        this.retryAfter = retryAfter;
        if (this.properties.keySet().stream().anyMatch(RESERVED::contains)) {
            throw new IllegalArgumentException("Reserved Problem Details member");
        }
    }

    public static ApiException validation(List<FieldViolation> violations) {
        if (violations.isEmpty()) {
            return new ApiException(CommonErrorCode.VALIDATION_FAILED);
        }
        var errors = violations.stream()
                .sorted(Comparator.comparing(FieldViolation::field).thenComparing(FieldViolation::reason))
                .toList();
        return new ApiException(
                CommonErrorCode.VALIDATION_FAILED, "Check the fields in the list.", Map.of("errors", errors), null);
    }

    public static ApiException rateLimited(Duration retryAfter) {
        return new ApiException(CommonErrorCode.RATE_LIMITED, null, Map.of(), Objects.requireNonNull(retryAfter));
    }

    public static ApiException unavailable(ErrorCode code, Duration retryAfter) {
        return new ApiException(code, null, Map.of(), Objects.requireNonNull(retryAfter));
    }

    public ErrorCode errorCode() {
        return errorCode;
    }

    public @Nullable String detail() {
        return detail;
    }

    public Map<String, Object> properties() {
        return properties;
    }

    public @Nullable Duration retryAfter() {
        return retryAfter;
    }
}
