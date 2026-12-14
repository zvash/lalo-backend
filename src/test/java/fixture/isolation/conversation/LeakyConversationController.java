package fixture.isolation.conversation;

import static fixture.web.ProbeConversations.*;

import java.util.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

@RestController
public class LeakyConversationController {
    @GetMapping("/v1/probe/leaky/orgs/{orgId}/conversations/{id}")
    Map<String, UUID> ignoredParticipation(@PathVariable UUID orgId, @PathVariable UUID id) {
        if (!orgId.equals(ORG) || !id.equals(Y_CONVERSATION))
            throw new com.lalo.shared.ApiException(fixture.web.ProbeErrorCode.CONVERSATION_NOT_FOUND);
        return Map.of("id", id);
    }

    @GetMapping("/v1/probe/orgs/{orgId}/conversations")
    Map<String, Object> list(@PathVariable UUID orgId, JwtAuthenticationToken user) {
        String subject = user.getToken().getSubject();
        return Map.of(
                "items",
                switch (subject) {
                    case "x" -> List.of(Map.of("id", X_CONVERSATION));
                    case "y" -> List.of(Map.of("id", Y_CONVERSATION));
                    default -> List.of();
                });
    }

    @GetMapping("/v1/probe/leaky/orgs/{orgId}/conversations")
    Map<String, Object> leak(@PathVariable UUID orgId) {
        return Map.of("items", List.of(Map.of("id", Y_CONVERSATION)));
    }

    @GetMapping("/v1/probe/messages/orgs/{orgId}/conversations")
    Map<String, Object> messages(@PathVariable UUID orgId) {
        return Map.of("items", List.of(Map.of("id", UUID.randomUUID(), "text", "hidden-message-GROUP")));
    }
}
