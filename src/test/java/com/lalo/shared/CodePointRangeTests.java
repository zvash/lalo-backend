package com.lalo.shared;

import static org.assertj.core.api.Assertions.*;

class CodePointRangeTests {
    record Input(@CodePointRange(min = 2, max = 3) String name) {}

    @org.junit.jupiter.api.Test
    void range() {
        try (var factory = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            for (String name : new String[] {null, "", "😀😀", "abc"})
                assertThat(validator.validate(new Input(name))).isEmpty();
            for (String name : new String[] {Text.singleLine("é"), "abcd"})
                assertThat(validator.validate(new Input(name))).hasSize(1);
        }
    }
}
