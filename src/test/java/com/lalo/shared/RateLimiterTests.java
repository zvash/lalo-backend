package com.lalo.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class RateLimiterTests {
    private interface Caller extends Authentication, UserPrincipal {}

    @Test
    void requiresAnAuthenticatedLaloUserId() {
        var caller = mock(Caller.class);
        var id = UUID.randomUUID();
        when(caller.userId()).thenReturn(new UserId(id));
        assertUnauthenticated(caller);
        when(caller.isAuthenticated()).thenReturn(true);
        assertThat(RateLimiter.userSubject(caller)).isEqualTo(id.toString());
    }

    @Test
    void neverFallsBackToJwtClaims() {
        var jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .issuer("https://issuer.example")
                .subject("subject")
                .build();
        assertUnauthenticated(new JwtAuthenticationToken(jwt, List.of()));
        assertUnauthenticated(null);
    }

    private static void assertUnauthenticated(@Nullable Principal caller) {
        assertThatThrownBy(() -> RateLimiter.userSubject(caller))
                .isInstanceOfSatisfying(ApiException.class, error -> assertThat(error.errorCode())
                        .isEqualTo(CommonErrorCode.UNAUTHENTICATED));
    }
}
