package com.lalo.organizations.internal.invitation;

import static org.assertj.core.api.Assertions.*;

import java.util.*;

class InvitationTokenTests {
    @org.junit.jupiter.api.Test
    void canonical() throws Exception {
        var tokens = new InvitationTokens();
        var seen = new HashSet<String>();
        for (int i = 0; i < 1000; i++) {
            var token = tokens.next();
            assertThat(token.value()).matches("[A-Za-z0-9_-]{43}");
            assertThat(seen.add(token.value())).isTrue();
            assertThat(java.security.MessageDigest.getInstance("SHA-256")
                            .digest(Base64.getUrlDecoder().decode(token.value())))
                    .isEqualTo(token.hash());
            assertThat(InvitationTokens.hashOf(token.value()).orElseThrow()).isEqualTo(token.hash());
            assertThat(token.toString()).doesNotContain(token.value());
        }
        for (var suffix : List.of("", "AA", "+", "/", "=", "B", "C", "D"))
            assertThat(InvitationTokens.hashOf("A".repeat(42) + suffix)).isEmpty();
    }
}
