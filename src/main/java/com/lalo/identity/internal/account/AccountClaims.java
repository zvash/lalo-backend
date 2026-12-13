package com.lalo.identity.internal.account;

import com.lalo.shared.Text;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

record AccountClaims(
        String issuer,
        String subject,
        Instant issuedAt,
        @Email String email,
        boolean emailVerified,
        String fullName,
        @Nullable String locale) {
    static AccountClaims from(Jwt jwt, Validator validator) {
        if (!(jwt.getClaims().get("email") instanceof String email)
                || email.isBlank()
                || email.indexOf('\0') >= 0
                || !validator.validateValue(AccountClaims.class, "email", email).isEmpty()) {
            throw new InvalidBearerTokenException("Invalid email.");
        }
        return new AccountClaims(
                jwt.getClaimAsString("iss"),
                jwt.getSubject(),
                jwt.getIssuedAt(),
                email,
                Boolean.TRUE.equals(jwt.getClaims().get("email_verified")),
                name(jwt),
                jwt.getClaims().get("locale") instanceof String locale ? locale : null);
    }

    private static String name(Jwt jwt) {
        String name = part(jwt, "name");
        if (name.isEmpty()) {
            name = (part(jwt, "given_name") + " " + part(jwt, "family_name")).strip();
        }
        if (name.isEmpty()) {
            return "Lalo user";
        }
        return Text.length(name) > 100 ? Text.singleLine(name.substring(0, name.offsetByCodePoints(0, 100))) : name;
    }

    private static String part(Jwt jwt, String claim) {
        if (!(jwt.getClaims().get(claim) instanceof String raw)) {
            return "";
        }
        String value = Text.singleLine(raw);
        return value.matches(Text.SINGLE_LINE_PATTERN) ? value : "";
    }

    @Override
    public String toString() {
        return "AccountClaims[issuer=" + issuer + "]";
    }
}
