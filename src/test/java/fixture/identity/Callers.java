package fixture.identity;

import com.lalo.shared.UserId;
import java.util.UUID;
import org.springframework.web.client.RestClient;

public final class Callers {
    private Callers() {}

    public static UserId userId(RestClient client, String token) {
        return new UserId(UUID.fromString(client.get()
                .uri("/v1/probe/whoami")
                .headers(h -> h.setBearerAuth(token))
                .retrieve()
                .body(String.class)));
    }
}
