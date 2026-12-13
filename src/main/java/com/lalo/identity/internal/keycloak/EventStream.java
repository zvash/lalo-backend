package com.lalo.identity.internal.keycloak;

enum EventStream {
    USER("user-events", "events"),
    ADMIN("admin-events", "admin-events");
    final String source;
    final String path;

    EventStream(String source, String path) {
        this.source = source;
        this.path = path;
    }
}
