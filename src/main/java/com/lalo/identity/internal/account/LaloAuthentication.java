package com.lalo.identity.internal.account;

import com.lalo.identity.CurrentUser;
import com.lalo.shared.UserId;
import com.lalo.shared.UserPrincipal;
import java.util.List;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

final class LaloAuthentication extends JwtAuthenticationToken implements UserPrincipal {
    private final CurrentUser user;

    LaloAuthentication(Jwt jwt, CurrentUser user) {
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
