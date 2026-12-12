package com.lalo.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class VisibilityTests {
    @Test
    void returnsTheVisibleResource() {
        var resource = new Object();
        assertThat(Visibility.orNotFound(Optional.of(resource), CommonErrorCode.NOT_FOUND))
                .isSameAs(resource);
    }

    @Test
    void emptyLookupThrowsTheSuppliedCode() {
        assertThatExceptionOfType(ApiException.class)
                .isThrownBy(() -> Visibility.orNotFound(Optional.empty(), CommonErrorCode.NOT_FOUND))
                .satisfies(failure -> assertThat(failure.errorCode()).isSameAs(CommonErrorCode.NOT_FOUND));
    }

    @Test
    void rejectsNon404CodesEvenWhenTheResourceIsVisible() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Visibility.orNotFound(Optional.of("visible"), CommonErrorCode.FORBIDDEN));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Visibility.orNotFound(Optional.empty(), CommonErrorCode.VALIDATION_FAILED));
    }
}
