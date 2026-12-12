package com.lalo.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ApiExceptionTests {

    @Test
    void exposesOnlyTheCodeInTheExceptionMessage() {
        var failure = new ApiException(
                CommonErrorCode.IDEMPOTENCY_KEY_IN_USE, "Try again soon.", Map.of(), Duration.ofSeconds(1));

        assertThat(failure.getMessage()).isEqualTo("IDEMPOTENCY_KEY_IN_USE");
        assertThat(failure.getStackTrace()).isEmpty();
        assertThat(failure.detail()).isEqualTo("Try again soon.");
        assertThat(failure.retryAfter()).isEqualTo(Duration.ofSeconds(1));
    }

    @Test
    void takesAnImmutableSnapshotOfExtensionMembers() {
        var properties = new HashMap<String, Object>();
        properties.put("limit", 10);
        var failure = new ApiException(CommonErrorCode.VALIDATION_FAILED, null, properties, null);
        properties.clear();

        assertThat(failure.properties()).containsOnlyKeys("limit").containsEntry("limit", 10);
        assertThatThrownBy(() -> failure.properties().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"type", "title", "status", "detail", "instance", "code", "traceId"})
    void rejectsReservedProblemMembers(String member) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ApiException(CommonErrorCode.NOT_FOUND, null, Map.of(member, "override"), null));
    }

    @Test
    void validationCopiesAndSortsViolationsByFieldThenReason() {
        var size = new FieldViolation("name", "SIZE", "Use 1 to 80 characters.");
        var blank = new FieldViolation("name", "NOT_BLANK", "Enter a value.");
        var member = new FieldViolation("memberIds[0]", "INVALID_FORMAT", "Enter a user ID.");
        var violations = new ArrayList<>(List.of(size, member, blank));
        var failure = ApiException.validation(violations);
        violations.clear();

        assertThat(failure.errorCode()).isEqualTo(CommonErrorCode.VALIDATION_FAILED);
        assertThat(failure.properties()).isEqualTo(Map.of("errors", List.of(member, blank, size)));
    }

    @Test
    void validationOmitsFieldErrorsWhenTheFieldIsUnknown() {
        var failure = ApiException.validation(List.of());

        assertThat(failure.errorCode()).isEqualTo(CommonErrorCode.VALIDATION_FAILED);
        assertThat(failure.properties()).isEmpty();
        assertThat(failure.detail()).isNull();
        assertThat(failure.retryAfter()).isNull();
    }

    @Test
    void rateLimitCarriesTheRetryDelaySeparatelyFromTheBody() {
        var failure = ApiException.rateLimited(Duration.ofSeconds(30));

        assertThat(failure.errorCode()).isEqualTo(CommonErrorCode.RATE_LIMITED);
        assertThat(failure.retryAfter()).isEqualTo(Duration.ofSeconds(30));
        assertThat(failure.properties()).isEmpty();
    }
}
