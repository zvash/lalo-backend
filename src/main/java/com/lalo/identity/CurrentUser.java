package com.lalo.identity;

import com.lalo.shared.UserId;

/** The signed-in user and verified account email, available as a controller parameter. */
public record CurrentUser(UserId userId, String email) {
    @Override
    public String toString() {
        return "CurrentUser[userId=" + userId.value() + ", email=<redacted>]";
    }
}
