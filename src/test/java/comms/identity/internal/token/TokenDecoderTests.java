package comms.identity.internal.token;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class TokenDecoderTests {
    private static final Instant NOW = Instant.parse("2026-12-13T12:00:00Z");
    private static final String ISSUER = "https://issuer.example/realms/comms";

    @Test
    void allowsExactlyThirtySecondsOfClockSkew() {
        assertThat(valid(b -> b.expiresAt(NOW.minusSeconds(30)))).isTrue();
        assertThat(valid(b -> b.expiresAt(NOW.minusSeconds(31)))).isFalse();
        assertThat(valid(b -> b.notBefore(NOW.plusSeconds(30)))).isTrue();
        assertThat(valid(b -> b.notBefore(NOW.plusSeconds(31)))).isFalse();
        assertThat(valid(b -> b.issuedAt(NOW.plusSeconds(30)))).isTrue();
        assertThat(valid(b -> b.issuedAt(NOW.plusSeconds(31)))).isFalse();
    }

    @Test
    void requiresDatesAndNonblankSubject() {
        for (String claim : List.of("exp", "iat", "sub")) {
            assertThat(valid(b -> b.claims(c -> c.remove(claim)))).as(claim).isFalse();
        }
        assertThat(valid(b -> b.subject(" "))).isFalse();
    }

    @Test
    void acceptsTheApiAudienceAloneOrAmongOtherAudiences() {
        assertThat(valid(b -> b.claim("aud", "comms-api"))).isTrue();
        assertThat(valid(b -> b.audience(List.of("comms-web", "comms-api")))).isTrue();
        assertThat(valid(b -> b.audience(List.of("comms-web")))).isFalse();
    }

    @Test
    void operatorTokensNeedTheirOwnAudience() {
        var token = Jwt.withTokenValue("test")
                .header("typ", "JWT")
                .claim("typ", "Bearer")
                .issuer(ISSUER)
                .subject("operator")
                .issuedAt(NOW)
                .expiresAt(NOW.plusSeconds(300));
        var validator = TokenDecoderConfiguration.validator(ISSUER, "comms-ops-api", Clock.fixed(NOW, ZoneOffset.UTC));
        for (var audience : List.of("comms-api", "grafana"))
            assertThat(validator
                            .validate(token.audience(List.of(audience)).build())
                            .hasErrors())
                    .isTrue();
        assertThat(validator
                        .validate(token.audience(List.of("comms-ops-api")).build())
                        .hasErrors())
                .isFalse();
    }

    private boolean valid(Consumer<Jwt.Builder> change) {
        var builder = Jwt.withTokenValue("test")
                .header("typ", "JWT")
                .claim("typ", "Bearer")
                .issuer(ISSUER)
                .subject("user")
                .audience(List.of("comms-api"))
                .issuedAt(NOW.minusSeconds(60))
                .expiresAt(NOW.plusSeconds(300));
        change.accept(builder);
        return !TokenDecoderConfiguration.validator(ISSUER, Clock.fixed(NOW, ZoneOffset.UTC))
                .validate(builder.build())
                .hasErrors();
    }
}
