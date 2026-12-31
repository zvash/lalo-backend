package comms.chat.internal.web;

import comms.chat.internal.message.MessageHistory;
import java.util.List;

@io.swagger.v3.oas.annotations.media.Schema(requiredProperties = {"hasMore", "items", "people"})
record MessagePageResponse(List<MessageResponse> items, boolean hasMore, List<PersonResponse> people) {
    static MessagePageResponse of(MessageHistory.Page page) {
        return new MessagePageResponse(
                page.items().stream().map(MessageResponse::of).toList(),
                page.hasMore(),
                page.people().stream().map(PersonResponse::of).toList());
    }
}
