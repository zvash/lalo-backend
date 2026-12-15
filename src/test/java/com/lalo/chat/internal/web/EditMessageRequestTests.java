package com.lalo.chat.internal.web;

import static com.lalo.identity.spi.MembershipStatus.*;
import static org.assertj.core.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.*;

class EditMessageRequestTests {
    @Test
    void normalized() {
        var req = new EditMessageRequest(" Canary é\r\n\u0001 ");
        assertThat(req.text()).isEqualTo(" Canary é\n ");
        assertThat(req.toString()).doesNotContain("Canary");
    }
}
