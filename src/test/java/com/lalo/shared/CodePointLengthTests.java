package com.lalo.shared;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CodePointLengthTests {
    @AutoClose
    static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();

    private static final Validator VALIDATOR = FACTORY.getValidator();

    record Name(@CodePointLength(max = 80) String value) {}

    record Message(@NotBlank @CodePointLength(max = 10_000) String text) {
        Message {
            text = Text.multiLine(text);
        }
    }

    @Test
    @DisplayName("GRP-02 accepts 80 emoji and rejects 81")
    void countsSupplementaryCharactersOnce() {
        assertThat(VALIDATOR.validate(new Name("😀".repeat(80)))).isEmpty();
        assertThat(VALIDATOR.validate(new Name("😀".repeat(81)))).hasSize(1);
    }

    @Test
    void leavesMissingAndEmptyValuesToOtherConstraints() {
        assertThat(VALIDATOR.validate(new Name(null))).isEmpty();
        assertThat(VALIDATOR.validate(new Name(""))).isEmpty();
    }

    @Test
    @DisplayName("CHT-03 counts surrounding whitespace in the 10,000 code point limit after NFC")
    void countsTheFullNormalizedMessage() {
        var text = " " + "e\u0301".repeat(9_998) + "\r\n";
        assertThat(VALIDATOR.validate(new Message(text))).isEmpty();
        assertThat(VALIDATOR.validate(new Message(text + " "))).hasSize(1);
    }

    @Test
    void rejectsBlankMessagesAfterControlRemoval() {
        assertThat(VALIDATOR.validate(new Message("\t\u0000 \r\n"))).hasSize(1);
    }
}
