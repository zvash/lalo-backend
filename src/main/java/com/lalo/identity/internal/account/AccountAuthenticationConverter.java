package com.lalo.identity.internal.account;

import com.lalo.identity.internal.IdentityErrorCode;
import com.lalo.shared.ApiException;
import jakarta.validation.Validator;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public final class AccountAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {
    private final AccountProvisioner provisioner;
    private final Validator validator;

    AccountAuthenticationConverter(AccountProvisioner provisioner, Validator validator) {
        this.provisioner = provisioner;
        this.validator = validator;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        var claims = AccountClaims.from(jwt, validator);
        if (!claims.emailVerified()) {
            throw new ApiException(IdentityErrorCode.EMAIL_NOT_VERIFIED);
        }
        return new LaloAuthentication(jwt, provisioner.resolve(claims));
    }
}
