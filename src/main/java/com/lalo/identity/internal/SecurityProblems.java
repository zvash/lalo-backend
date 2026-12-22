package com.lalo.identity.internal;

import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.servlet.HandlerExceptionResolver;

/** Problem Details for both filter chains (TRD 9.4). */
final class SecurityProblems {
    private SecurityProblems() {}

    static AuthenticationEntryPoint entryPoint(HandlerExceptionResolver resolver) {
        return (request, response, failure) -> {
            if (!response.isCommitted()) {
                // Decoder descriptions may contain token data. Only send the standard challenge and error
                // code.
                String challenge =
                        failure instanceof OAuth2AuthenticationException ? "Bearer error=\"invalid_token\"" : "Bearer";
                response.setHeader(HttpHeaders.WWW_AUTHENTICATE, challenge);
                resolver.resolveException(request, response, null, failure);
            }
        };
    }

    static AccessDeniedHandler accessDenied(HandlerExceptionResolver resolver) {
        return (request, response, failure) -> {
            if (!response.isCommitted()) {
                resolver.resolveException(request, response, null, failure);
            }
        };
    }
}
