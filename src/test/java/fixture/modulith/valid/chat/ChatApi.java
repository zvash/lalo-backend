package fixture.modulith.valid.chat;

import fixture.modulith.valid.shared.UserId;

public interface ChatApi {
    int countMessages(UserId user);
}
