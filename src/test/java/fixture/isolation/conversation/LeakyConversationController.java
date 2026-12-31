package fixture.isolation.conversation;

import static fixture.web.ProbeConversations.*;

import java.util.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

@RestController
public class LeakyConversationController {
    @GetMapping("/v1/probe/leaky/workspaces/{workspaceId}/conversations/{id}")
    Map<String, UUID> ignoredParticipation(@PathVariable UUID workspaceId, @PathVariable UUID id) {
        if (!workspaceId.equals(ORG) || !id.equals(Y_CONVERSATION))
            throw new comms.shared.ApiException(fixture.web.ProbeErrorCode.CONVERSATION_NOT_FOUND);
        return Map.of("id", id);
    }

    @GetMapping("/v1/probe/workspaces/{workspaceId}/conversations")
    Map<String, Object> list(@PathVariable UUID workspaceId, JwtAuthenticationToken user) {
        String subject = user.getToken().getSubject();
        return Map.of(
                "items",
                switch (subject) {
                    case "x" -> List.of(Map.of("id", X_CONVERSATION));
                    case "y" -> List.of(Map.of("id", Y_CONVERSATION));
                    default -> List.of();
                });
    }

    @GetMapping("/v1/probe/leaky/workspaces/{workspaceId}/conversations")
    Map<String, Object> leak(@PathVariable UUID workspaceId) {
        return Map.of("items", List.of(Map.of("id", Y_CONVERSATION)));
    }

    @GetMapping("/v1/probe/messages/workspaces/{workspaceId}/conversations")
    Map<String, Object> messages(@PathVariable UUID workspaceId) {
        return Map.of("items", List.of(Map.of("id", UUID.randomUUID(), "text", "hidden-message-GROUP")));
    }
}
