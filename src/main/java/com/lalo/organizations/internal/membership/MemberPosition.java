package com.lalo.organizations.internal.membership;

import java.util.Objects;
import java.util.UUID;

public record MemberPosition(int version, String sort, UUID userId) {
    public MemberPosition {
        if (version != 1 || !"userIdAsc".equals(sort)) throw new IllegalArgumentException("Invalid member position");
        Objects.requireNonNull(userId);
    }
}
