package com.lalo.search.internal.query;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.lalo.shared.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class SearchTextTests {
    @Test
    void normalized() {
        assertThat(SearchText.member("  e\ń\u200f ")).isEqualTo("é\u200f");
        assertThat(SearchText.message(" ")).isNull();
        assertThat(SearchText.member("😀".repeat(100))).hasSize(200);
        for (var text : List.of(" ", "x".repeat(101), "x\u2028"))
            assertThatThrownBy(() -> SearchText.member(text)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> SearchText.message("😀".repeat(201))).isInstanceOf(ApiException.class);
    }
}
