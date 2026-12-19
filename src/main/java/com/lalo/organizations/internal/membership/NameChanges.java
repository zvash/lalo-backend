package com.lalo.organizations.internal.membership;

import com.lalo.organizations.MemberName;
import org.jspecify.annotations.Nullable;

/** Null keeps the current value. An empty nickname clears it. */
public record NameChanges(
        @Nullable String username, @Nullable String nickname) {
    MemberName applyTo(MemberName current) {
        return new MemberName(
                username == null ? current.username() : username,
                nickname == null ? current.nickname() : nickname.isEmpty() ? null : nickname);
    }

    @Override
    public String toString() {
        return "NameChanges[redacted]";
    }
}
