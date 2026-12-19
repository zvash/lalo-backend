package com.lalo.chat.internal.conversation;

import com.lalo.shared.UserId;
import org.jspecify.annotations.Nullable;

public record Person(
        UserId userId, @Nullable String username, @Nullable String nickname, Status status) {
    public enum Status {
        ACTIVE,
        REMOVED
    } // DELETED from milestone 20 (Q2 c)

    @Override
    public String toString() {
        return "Person[userId=" + userId.value() + ", status=" + status + "]";
    }
}
