package com.lalo.shared;

import java.util.Objects;
import java.util.UUID;

public record OrgId(UUID value) {
    public OrgId {
        Objects.requireNonNull(value, "value");
    }
}
