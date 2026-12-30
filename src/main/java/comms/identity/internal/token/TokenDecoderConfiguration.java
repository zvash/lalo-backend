package comms.identity.internal.token;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtTypeValidator;
import org.springframework.security.oauth2.jwt.MappedJwtClaimSetConverter;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

@Configuration(proxyBeanMethods = false)
class TokenDecoderConfiguration {
    private static final String AUDIENCE = "comms-api";
    private static final String OPERATOR_AUDIENCE = "comms-ops-api";
    private static final Duration CLOCK_SKEW = Duration.ofSeconds(30);

    @Bean
    JwtDecoder jwtDecoder(
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer,
            @Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri}") String jwkSetUri,
            Clock clock) {
        return decoder(jwkSetUri, validator(issuer, AUDIENCE, clock));
    }

    /** Operators sign in to realm comms-ops (TRD 12.1). The wrapper keeps one JwtDecoder bean for end users. */
    @Bean
    OperatorTokens operatorTokens(
            @Value("${comms.ops.issuer-uri}") String issuer,
            @Value("${comms.ops.jwk-set-uri}") String jwkSetUri,
            Clock clock) {
        return new OperatorTokens(decoder(jwkSetUri, validator(issuer, OPERATOR_AUDIENCE, clock)));
    }

    private static JwtDecoder decoder(String jwkSetUri, OAuth2TokenValidator<Jwt> validator) {
        var requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(Duration.ofSeconds(1));
        requests.setReadTimeout(Duration.ofSeconds(2));
        var decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri)
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .restOperations(new RestTemplate(requests))
                .build();
        // Keep the exact issuer and the original JSON types of email and email_verified.
        var converter = MappedJwtClaimSetConverter.withDefaults(Map.of(JwtClaimNames.ISS, value -> value));
        decoder.setClaimSetConverter(claims -> {
            // Spring can synthesize iat from exp and convert a non-string subject to text.
            if (!(claims.get(JwtClaimNames.IAT) instanceof Date)
                    || !(claims.get(JwtClaimNames.SUB) instanceof String)) {
                throw new BadJwtException("Invalid access token.");
            }
            return converter.convert(claims);
        });
        decoder.setJwtValidator(validator);
        return decoder;
    }

    static OAuth2TokenValidator<Jwt> validator(String issuer, Clock clock) {
        return validator(issuer, AUDIENCE, clock);
    }

    static OAuth2TokenValidator<Jwt> validator(String issuer, String audience, Clock clock) {
        var time = new JwtTimestampValidator(CLOCK_SKEW);
        time.setClock(clock);
        time.setAllowEmptyExpiryClaim(false);
        // Jwt construction also requires iat < exp when both timestamps are present.
        return new DelegatingOAuth2TokenValidator<>(List.of(
                time,
                new JwtClaimValidator<Instant>(
                        JwtClaimNames.IAT,
                        iat -> iat != null && !iat.isAfter(clock.instant().plus(CLOCK_SKEW))),
                new JwtClaimValidator<Object>(JwtClaimNames.ISS, issuer::equals),
                new JwtClaimValidator<String>(JwtClaimNames.SUB, StringUtils::hasText),
                new JwtClaimValidator<Object>(
                        JwtClaimNames.AUD,
                        aud -> audience.equals(aud) || aud instanceof List<?> values && values.contains(audience)),
                JwtTypeValidator.jwt(),
                new JwtClaimValidator<Object>("typ", "Bearer"::equals)));
    }
}
