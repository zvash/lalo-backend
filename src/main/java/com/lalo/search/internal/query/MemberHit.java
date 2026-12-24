package com.lalo.search.internal.query;

import com.lalo.shared.UserId;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** email is null unless the query asked for it; highlights never contain EMAIL then (TRD 11.3). */
public record MemberHit(
        UserId userId,
        String username,
        @Nullable String nickname,
        @Nullable String email,
        Map<MemberField, List<TextPart>> highlights,
        MemberSortKey key) {
    @Override
    public String toString() {
        return "MemberHit[redacted]";
    }
}
