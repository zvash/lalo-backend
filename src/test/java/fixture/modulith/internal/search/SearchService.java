package fixture.modulith.internal.search;

import fixture.modulith.internal.chat.internal.ChatStore;

class SearchService {
    int countMessages(ChatStore store) {
        return store.countMessages();
    }
}
