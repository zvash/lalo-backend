package com.lalo.identity.internal;

import com.lalo.identity.internal.token.OperatorTokens;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.servlet.HandlerExceptionResolver;

/** TRD 9.2 and 12.1: /ops accepts only tokens of realm lalo-ops with the role lalo-operator. It never looks up or
 *  provisions a Lalo user. The end-user chain keeps rejecting operator tokens, because its issuer differs. */
@Configuration(proxyBeanMethods = false)
class OperationsSecurityConfiguration {
    static final String ROLE = "lalo-operator";

    @Bean
    @Order(1)
    SecurityFilterChain operationsFilterChain(
            HttpSecurity http,
            OperatorTokens tokens,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
        var entryPoint = SecurityProblems.entryPoint(resolver);
        var denied = SecurityProblems.accessDenied(resolver);
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(OperationsSecurityConfiguration::roles);
        return http.securityMatcher("/ops/**")
                .authorizeHttpRequests(requests -> requests.anyRequest().hasAuthority(ROLE))
                // Bearer tokens only, never cookies.
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(
                        errors -> errors.authenticationEntryPoint(entryPoint).accessDeniedHandler(denied))
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(jwt -> jwt.decoder(tokens.decoder()).jwtAuthenticationConverter(converter))
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(denied))
                .build();
    }

    /** Keycloak puts realm roles into {@code realm_access.roles}. Ignore every other shape. */
    static Collection<GrantedAuthority> roles(Jwt jwt) {
        return jwt.getClaims().get("realm_access") instanceof Map<?, ?> access
                        && access.get("roles") instanceof List<?> roles
                        && roles.contains(ROLE)
                ? List.of(new SimpleGrantedAuthority(ROLE))
                : List.of();
    }
}
