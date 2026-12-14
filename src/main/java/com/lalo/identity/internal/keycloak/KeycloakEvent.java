package com.lalo.identity.internal.keycloak;

import com.lalo.identity.*;
import com.lalo.shared.UserId;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/** Discard raw payloads before opening a database transaction. */
record KeycloakEvent(
        String sourceId,
        Instant time,
        AuditAction action,
        @Nullable String subject,
        boolean operator) {
    private static final Pattern RESET = Pattern.compile("users/([^/]+)/reset-password");

    static Optional<KeycloakEvent> parse(EventStream stream, JsonNode row) {
        var id = row.path("id").asString("");
        if (!id.matches("[A-Za-z0-9_-]{1,128}")) throw new IllegalStateException("Missing stable event ID");
        var key = "lalo:" + stream.source + ":" + id;
        var time = Instant.ofEpochMilli(row.get("time").asLong());
        if (stream == EventStream.ADMIN) {
            var reset = RESET.matcher(row.path("resourcePath").asString(""));
            if (row.hasNonNull("error")
                    || !"ACTION".equals(row.path("operationType").asString(""))
                    || !"USER".equals(row.path("resourceType").asString(""))
                    || !reset.matches()) return Optional.empty();
            return Optional.of(new KeycloakEvent(key, time, AuditAction.PASSWORD_CHANGED, reset.group(1), true));
        }
        var details = row.path("details");
        if ("client_credentials".equals(details.path("grant_type").asString(""))
                || "lalo-backend-events".equals(row.path("clientId").asString(""))) return Optional.empty();
        var action =
                switch (row.path("type").asString("")) {
                    case "LOGIN" -> row.hasNonNull("error") ? null : AuditAction.SIGN_IN;
                    case "LOGIN_ERROR" -> AuditAction.SIGN_IN_FAILED;
                    case "UPDATE_CREDENTIAL" ->
                        !row.hasNonNull("error")
                                        && "password"
                                                .equals(details.path("credential_type")
                                                        .asString(""))
                                ? AuditAction.PASSWORD_CHANGED
                                : null;
                    default -> null;
                };
        return action == null
                ? Optional.empty()
                : Optional.of(
                        new KeycloakEvent(key, time, action, row.path("userId").asString(null), false));
    }

    AuditEntry resolve(@Nullable UserId linked) {
        var actor = operator || action == AuditAction.SIGN_IN_FAILED ? null : linked;
        var target = action == AuditAction.SIGN_IN || linked == null ? null : linked.value();
        return new AuditEntry(
                action,
                null,
                actor,
                target == null ? null : AuditTargetType.USER,
                target,
                operator ? Map.of("by", "OPERATOR") : Map.of());
    }

    @Override
    public String toString() {
        return "KeycloakEvent[action=" + action + "]";
    }
}
