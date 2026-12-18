package com.lalo.chat.internal.web;

import com.lalo.chat.internal.message.MessageHistory;
import java.util.List;

record MessagePageResponse(List<MessageResponse> items, boolean hasMore, List<PersonResponse> people) {
    static MessagePageResponse of(MessageHistory.Page page) {
        return new MessagePageResponse(
                page.items().stream().map(MessageResponse::of).toList(),
                page.hasMore(),
                page.people().stream().map(PersonResponse::of).toList());
    }
}
