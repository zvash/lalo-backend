package com.lalo.identity;

import static org.assertj.core.api.Assertions.*;

import com.lalo.shared.*;
import java.util.*;

class AuditEntryTests {
    @org.junit.jupiter.api.Test
    void names() {
        var id = new UserId(UUID.randomUUID());
        var org = new OrgId(UUID.randomUUID());
        assertThatThrownBy(() -> new AuditEntry(
                        AuditAction.MEMBER_USERNAME_CHANGED,
                        org,
                        id,
                        AuditTargetType.USER,
                        id.value(),
                        Map.of("name", "unsafe")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AuditEntry(
                        AuditAction.MEMBER_USERNAME_CHANGED,
                        org,
                        id,
                        AuditTargetType.USER,
                        UUID.randomUUID(),
                        Map.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
