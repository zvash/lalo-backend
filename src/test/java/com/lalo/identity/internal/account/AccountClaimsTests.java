package com.lalo.identity.internal.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

class AccountClaimsTests {
    private static final Validator VALIDATOR =
            Validation.buildDefaultValidatorFactory().getValidator();

    private Jwt.Builder token() {
        return Jwt.withTokenValue("secret")
                .header("alg", "RS256")
                .issuer("https://issuer.test")
                .subject("private-id")
                .issuedAt(Instant.EPOCH)
                .claim("email", "private@example.test")
                .claim("email_verified", true);
    }

    @Test
    void extractsVerifiedClaimsAndRedactsPrivateData() {
        var claims = AccountClaims.from(
                token().claim("name", "  Jo\nse\u0301 ").claim("locale", "es").build(), VALIDATOR);
        assertThat(claims.fullName()).isEqualTo("José");
        assertThat(claims.locale()).isEqualTo("es");
        assertThat(claims.emailVerified()).isTrue();
        assertThat(claims.email()).isEqualTo("private@example.test");
        assertThat(claims.subject()).isEqualTo("private-id");
        assertThat(claims.issuedAt()).isEqualTo(Instant.EPOCH);
        assertThat(claims.toString()).isEqualTo("AccountClaims[issuer=https://issuer.test]");
    }

    @Test
    void fallsBackToUsablePartsThenNeutralName() {
        assertThat(AccountClaims.from(
                                token().claim("name", "bad\u2028name")
                                        .claim("given_name", " A ")
                                        .claim("family_name", " B ")
                                        .build(),
                                VALIDATOR)
                        .fullName())
                .isEqualTo("A B");
        assertThat(AccountClaims.from(
                                token().claim("name", 5)
                                        .claim("family_name", "Smith")
                                        .build(),
                                VALIDATOR)
                        .fullName())
                .isEqualTo("Smith");
        assertThat(AccountClaims.from(token().claim("name", " \t ").build(), VALIDATOR)
                        .fullName())
                .isEqualTo("Lalo user");
    }

    @Test
    void truncatesAtCodePointBoundary() {
        assertThat(AccountClaims.from(token().claim("name", "😀".repeat(101)).build(), VALIDATOR)
                        .fullName())
                .isEqualTo("😀".repeat(100));
    }

    @Test
    void rejectsMalformedEmailBeforeCheckingVerification() {
        assertThatThrownBy(() -> AccountClaims.from(
                        token().claim("email", "a..b@test.com")
                                .claim("email_verified", false)
                                .build(),
                        VALIDATOR))
                .isInstanceOf(InvalidBearerTokenException.class);
    }
}
