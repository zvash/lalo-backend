package com.lalo.shared;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TextTests {
    @Test
    void leavesMissingValuesForBeanValidation() {
        assertThat(Text.multiLine(null)).isNull();
        assertThat(Text.singleLine(null)).isNull();
    }

    @Test
    void removesControlsBeforeComposingAccents() {
        var input = "Cafe\u0301 e\u0000\u0301\u0007\u001b\u007f\u0085\u009f";
        assertThat(Text.singleLine(input)).isEqualTo("Café é");
        assertThat(Text.multiLine(input)).isEqualTo("Café é");
    }

    @Test
    @DisplayName("CHT-04 preserves indentation, spaces and Unicode separators while normalizing line endings")
    void preservesMessageLayout() {
        assertThat(Text.multiLine("  a\r\n\tb\rc\n\n\u2028d\u2029  ")).isEqualTo("  a\n\tb\nc\n\n\u2028d\u2029  ");
    }

    @Test
    void trimsUnicodeSpacesAndRemovesAllControlsInNames() {
        assertThat(Text.singleLine("\u2003 \tA\nB\r\nC\tD  E \u00a0")).isEqualTo("ABCD  E");
        assertThat(Text.singleLine(" \u0007 ")).isEmpty();
    }

    @Test
    @DisplayName("CHT-03 and GRP-02 preserve joined emoji and right-to-left formatting")
    void preservesFormattingAndCountsEachCodePoint() {
        var text = "\u2067سلام\u2069 👩\u200d💻";
        assertThat(Text.singleLine(text)).isEqualTo(text);
        assertThat(Text.multiLine(text)).isEqualTo(text);
        assertThat(Text.length("👩\u200d💻")).isEqualTo(3);
    }
}
