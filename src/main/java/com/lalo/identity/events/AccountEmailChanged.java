package com.lalo.identity.events;

import com.lalo.shared.UserId;

/** The verified address at a particular version of the account. */
public record AccountEmailChanged(UserId userId, String newEmail, long emailVersion) {
    @Override
    public String toString() {
        return "AccountEmailChanged[userId=" + userId.value() + ", newEmail=<redacted>, emailVersion=" + emailVersion
                + "]";
    }
}
