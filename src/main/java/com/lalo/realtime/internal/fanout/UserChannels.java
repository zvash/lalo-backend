package com.lalo.realtime.internal.fanout;

import com.lalo.shared.UserId;

final class UserChannels {
    private UserChannels() {}

    static String name(UserId user) {
        return "rt:u:{" + user.value() + "}";
    }
}
