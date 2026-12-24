package com.lalo.search.internal.query;

import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public record MemberQuery(
        OrgId org, String text, boolean withEmail, @Nullable MemberSortKey after, int limit, UserId caller) {
    public MemberQuery {
        Objects.requireNonNull(org);
        Objects.requireNonNull(caller);
        Objects.requireNonNull(text);
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("Invalid limit");
    }

    @Override
    public String toString() {
        return "MemberQuery[redacted]";
    }
}
