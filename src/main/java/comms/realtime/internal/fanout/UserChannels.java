package comms.realtime.internal.fanout;

import comms.shared.UserId;

final class UserChannels {
    private UserChannels() {}

    static String name(UserId user) {
        return "rt:u:{" + user.value() + "}";
    }
}
