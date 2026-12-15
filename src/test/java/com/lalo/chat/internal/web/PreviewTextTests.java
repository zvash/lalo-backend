package com.lalo.chat.internal.web;

import static com.lalo.identity.spi.MembershipStatus.*;
import static org.assertj.core.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.*;

class PreviewTextTests {
    @Test
    void boundaries() {
        for (int n : List.of(199, 200, 201))
            assertThat(PreviewText.of("ب".repeat(n)))
                    .isEqualTo(new PreviewText.Cut("ب".repeat(Math.min(n, 200)), n > 200));
        for (var cluster : List.of("🇮🇷", "👍🏽", "👨‍👩‍👧‍👦", "é")) {
            var prefix = "a".repeat(199);
            assertThat(PreviewText.of(prefix + cluster)).isEqualTo(new PreviewText.Cut(prefix, true));
        }
        assertThat(PreviewText.of("e" + "́".repeat(201))).isEqualTo(new PreviewText.Cut("", true));
    }
}
