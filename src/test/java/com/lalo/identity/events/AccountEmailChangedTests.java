package com.lalo.identity.events;

import static org.assertj.core.api.Assertions.assertThat;

import com.lalo.shared.UserId;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AccountEmailChangedTests {
    @Test
    void redactsEmail() {
        var event = new AccountEmailChanged(new UserId(UUID.randomUUID()), "private@example.test", 3);
        assertThat(event.toString())
                .contains("newEmail=<redacted>", "emailVersion=3")
                .doesNotContain(event.newEmail());
    }
}
