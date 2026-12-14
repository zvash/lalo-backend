package com.lalo.organizations.internal.invitation;

import static org.assertj.core.api.Assertions.*;

import com.lalo.shared.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class InvitationAddressesTests {
    @Test
    void normalize() {
        assertThat(InvitationAddresses.normalize(List.of(" Ines@acme.test ", "A+b@foo.net", "ines@acme.test")))
                .containsExactly("ines@acme.test", "a+b@foo.net");
    }

    @Test
    void indexedErrors() {
        for (String invalid : List.of(
                "K@foo.net",
                "a",
                "a@@b.net",
                "a b@b.net",
                "x@b.net\n",
                "a".repeat(65) + "@b.net",
                "x@b",
                "a..b@b.net",
                "x@-b.net",
                "a@" + "a.".repeat(126) + "b")) {
            assertThatThrownBy(() -> InvitationAddresses.normalize(List.of("a@b.net", "a@b.net", "c@b.net", invalid)))
                    .isInstanceOfSatisfying(ApiException.class, e -> assertThat(
                                    e.properties().get("errors").toString())
                            .contains("emails[3]"));
        }
    }
}
