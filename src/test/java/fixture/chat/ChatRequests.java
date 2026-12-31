package fixture.chat;

import comms.shared.*;
import fixture.identity.AccessRequests;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.*;

public class ChatRequests extends AccessRequests {

    public ChatRequests(int port) {
        super(port);
    }

    public static String path(WorkspaceId org) {
        return "/v1/workspaces/" + org.value() + "/conversations/";
    }

    public ResponseEntity<String> direct(WorkspaceId org, UserId peer) {
        return open(org, Map.of("userId", peer.value()), MediaType.APPLICATION_JSON);
    }

    public ResponseEntity<String> send(WorkspaceId org, java.util.UUID id, Object body) {
        return client.post()
                .uri(path(org) + id + "/messages")
                .headers(h -> h.setBearerAuth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .toEntity(String.class);
    }

    public ResponseEntity<String> open(WorkspaceId org, Object body, MediaType type) {
        return client.post()
                .uri(path(org) + "direct")
                .headers(h -> h.setBearerAuth(token))
                .contentType(type)
                .body(body)
                .retrieve()
                .toEntity(String.class);
    }

    public ResponseEntity<String> read(WorkspaceId org, Object id, Object payload) {
        return client.put()
                .uri(path(org) + id + "/read")
                .headers(h -> h.setBearerAuth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .toEntity(String.class);
    }

    public ResponseEntity<String> edit(WorkspaceId org, UUID id, Object message, Object data) {
        return client.patch()
                .uri(path(org) + id + "/messages/" + message)
                .headers(h -> h.setBearerAuth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(data)
                .retrieve()
                .toEntity(String.class);
    }

    public ResponseEntity<String> deleteMessage(WorkspaceId org, UUID id, Object message) {
        return client.delete()
                .uri(path(org) + id + "/messages/" + message)
                .headers(h -> h.setBearerAuth(token))
                .retrieve()
                .toEntity(String.class);
    }
}
