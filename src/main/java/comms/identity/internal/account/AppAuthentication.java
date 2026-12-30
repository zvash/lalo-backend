package comms.identity.internal.account;

import comms.identity.CurrentUser;
import comms.shared.UserId;
import comms.shared.UserPrincipal;
import java.util.List;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

final class AppAuthentication extends JwtAuthenticationToken implements UserPrincipal {
    private final CurrentUser user;

    AppAuthentication(Jwt jwt, CurrentUser user) {
        super(jwt, List.of(), user.userId().value().toString());
        this.user = user;
    }

    @Override
    public UserId userId() {
        return user.userId();
    }

    CurrentUser currentUser() {
        return user;
    }
}
