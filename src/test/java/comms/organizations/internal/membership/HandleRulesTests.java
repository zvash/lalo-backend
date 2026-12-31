package comms.organizations.internal.membership;

import static org.assertj.core.api.Assertions.*;

import comms.shared.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class HandleRulesTests {
    @ParameterizedTest
    @ValueSource(
            strings = {
                "admin",
                "support",
                "api",
                "login",
                "settings",
                "null",
                "undefined",
                "everyone",
                "channel",
                "group",
                "here",
                "all"
            })
    void reserved(String name) {
        assertThatThrownBy(() -> Usernames.require(" " + name.toUpperCase(java.util.Locale.ROOT) + " "))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.errorCode()).isEqualTo(CommonErrorCode.VALIDATION_FAILED);
                    assertThat(e.properties().get("errors").toString()).contains("RESERVED");
                });
        assertThat(Usernames.base(name)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "1abc",
                "a!b",
                "a..b",
                "ab.",
                "-ab",
                "ab_",
                "ab-",
                "a-_b",
                "a.-b",
                "a_.b",
                "آbc",
                "a b",
                "a@b",
                "ab",
                "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
            })
    void invalid(String name) {
        assertThatThrownBy(() -> Usernames.require(name)).hasMessage("VALIDATION_FAILED");
    }

    @Test
    void foldsAndCuts() {
        assertThat(Usernames.require(" A.1_B-c ")).isEqualTo("a.1_b-c");
        assertThat(Usernames.require("a".repeat(30))).hasSize(30);
        assertThat(Usernames.base("012.45 Éléonore 22")).contains("eleonore.22");
        assertThat(Usernames.base("12345")).isEmpty();
        assertThat(Usernames.base("a".repeat(50))).contains("a".repeat(26));
        assertThat(Usernames.withSuffix("a".repeat(26), 1000)).isEqualTo("a".repeat(25) + "-1000");
    }
}
