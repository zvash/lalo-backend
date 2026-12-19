package com.lalo.realtime.internal.envelope;

import com.fasterxml.jackson.annotation.JsonValue;

public enum EventType {
    POSTED("message.created"),
    EDITED("message.updated"),
    DELETED("message.deleted"),
    CREATED("conversation.created"),
    READ("conversation.read"),
    JOINED("conversation.joined"),
    LEFT("conversation.left"),
    UPDATED("conversation.updated");

    private final String wire;

    EventType(String wire) {
        this.wire = wire;
    }

    @JsonValue
    public String wire() {
        return wire;
    }

    public boolean message() {
        return this == POSTED || this == EDITED || this == DELETED;
    }
}
