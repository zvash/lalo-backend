package com.lalo.chat.internal.group;

import com.lalo.chat.events.SystemEventType;
import com.lalo.shared.UserId;
import java.util.ArrayList;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

public final class SystemEvents {
    private static final JsonMapper JSON = new JsonMapper();

    private SystemEvents() {}

    public static String write(SystemEvent event) {
        var node = JSON.createObjectNode().put("type", event.type().name());
        if (event.actorId() == null) node.putNull("actorId");
        else node.put("actorId", event.actorId().value().toString());
        var users = node.putArray("userIds");
        event.userIds().forEach(id -> users.add(id.value().toString()));
        if (event.name() != null) node.put("name", event.name());
        return JSON.writeValueAsString(node);
    }

    public static SystemEvent read(String raw) {
        try {
            var node = JSON.readTree(raw);
            var actor = node.required("actorId");
            var users = node.required("userIds");
            if (!users.isArray()) throw new IllegalArgumentException();
            var ids = new ArrayList<UserId>();
            for (var id : users) ids.add(new UserId(UUID.fromString(id.stringValue())));
            return new SystemEvent(
                    SystemEventType.valueOf(node.required("type").stringValue()),
                    actor.isNull() ? null : new UserId(UUID.fromString(actor.stringValue())),
                    ids,
                    node.has("name") ? node.get("name").stringValue() : null);
        } catch (RuntimeException invalid) {
            throw new IllegalStateException("Invalid stored group event");
        }
    }
}
