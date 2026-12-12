package com.lalo.shared.internal.web;

import static java.nio.charset.StandardCharsets.UTF_16LE;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.lalo.shared.ApiException;
import com.lalo.shared.CommonErrorCode;
import com.lalo.shared.FieldViolation;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CursorCodecTests {
    private final JsonCursorCodec codec = new JsonCursorCodec();

    record Position(int version, int id) {}

    @Test
    void roundTripsUnpaddedBase64UrlJson() {
        var position = new Position(1, 25);
        var cursor = codec.encode(position);
        assertThat(cursor).isEqualTo(base64("{\"version\":1,\"id\":25}"));
        assertThat(codec.decode(cursor, Position.class)).isEqualTo(position);
    }

    @Test
    void enforcesTheEncodedLengthOnBothSides() {
        record LargePosition(int version, String key) {}
        var position = new LargePosition(1, "x".repeat(384 - "{\"version\":1,\"key\":\"\"}".length()));
        var cursor = codec.encode(position);
        assertThat(cursor).hasSize(512);
        assertThat(codec.decode(cursor, LargePosition.class)).isEqualTo(position);
        assertThatIllegalArgumentException().isThrownBy(() -> codec.encode(new LargePosition(1, position.key() + "x")));
        assertInvalid(base64("{\"version\":1,\"id\":25}" + " ".repeat(384)));
    }

    @Test
    void rejectsGarbageAndPadding() {
        assertInvalid("");
        assertInvalid("%%%");
        assertInvalid(base64("{\"version\":1,\"id\":1}") + "=");
    }

    @Test
    void requiresUtf8Json() {
        var bytes = "{\"version\":1,\"id\":1}".getBytes(UTF_16LE);
        assertInvalid(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
    }

    @Test
    void rejectsNumbersInStringFields() {
        record TextPosition(int version, String key) {}
        var cursor = base64("{\"version\":1,\"key\":123}");
        assertThatExceptionOfType(ApiException.class).isThrownBy(() -> codec.decode(cursor, TextPosition.class));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{",
                "null",
                "[]",
                "{}",
                "{\"version\":1}",
                "{\"version\":1,\"id\":null}",
                "{\"version\":1,\"id\":\"2\"}",
                "{\"version\":1,\"id\":2.5}",
                "{\"version\":1,\"id\":true}",
                "{\"version\":1,\"id\":2,\"extra\":3}",
                "{\"version\":1,\"id\":1,\"id\":2}",
                "{\"version\":1,\"id\":2} {}"
            })
    void rejectsMalformedJsonAndWrongShapesOrTypes(String json) {
        assertInvalid(base64(json));
    }

    private static String base64(String json) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(UTF_8));
    }

    private void assertInvalid(String cursor) {
        assertThatExceptionOfType(ApiException.class)
                .isThrownBy(() -> codec.decode(cursor, Position.class))
                .satisfies(error -> {
                    assertThat(error.errorCode()).isSameAs(CommonErrorCode.VALIDATION_FAILED);
                    assertThat(error.properties())
                            .isEqualTo(Map.of(
                                    "errors",
                                    List.of(new FieldViolation(
                                            "cursor", "INVALID_FORMAT", "Use the correct format."))));
                });
    }
}
