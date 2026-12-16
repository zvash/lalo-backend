package com.lalo.identity.internal;

import com.lalo.identity.internal.account.AccountAuthenticationConverter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.servlet.HandlerExceptionResolver;

@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            AccountAuthenticationConverter converter,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
        AuthenticationEntryPoint entryPoint = (request, response, failure) -> {
            if (!response.isCommitted()) {
                // Decoder descriptions may contain token data. Only send the standard challenge and error
                // code.
                String challenge =
                        failure instanceof OAuth2AuthenticationException ? "Bearer error=\"invalid_token\"" : "Bearer";
                response.setHeader(HttpHeaders.WWW_AUTHENTICATE, challenge);
                resolver.resolveException(request, response, null, failure);
            }
        };
        AccessDeniedHandler denied = (request, response, failure) -> {
            if (!response.isCommitted()) {
                resolver.resolveException(request, response, null, failure);
            }
        };
        var preview = org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher.withDefaults()
                .matcher(org.springframework.http.HttpMethod.GET, "/v1/invitations/{token}");
        var realtime = org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher.withDefaults()
                .matcher(org.springframework.http.HttpMethod.GET, "/v1/realtime");
        var bearer = new org.springframework.security.oauth2.server.resource.web.authentication
                .BearerTokenAuthenticationConverter();
        return http.authorizeHttpRequests(requests -> requests.requestMatchers(preview, realtime)
                        .permitAll()
                        // Actuator is only on the management port (8081), which the edge never exposes.
                        .requestMatchers("/actuator/**")
                        .permitAll()
                        // Outside local these handlers are disabled, so anonymous requests get the normal 404.
                        .requestMatchers(
                                "/v3/api-docs",
                                "/v3/api-docs/**",
                                "/v3/api-docs.yaml",
                                "/swagger-ui.html",
                                "/swagger-ui/**")
                        .permitAll()
                        .anyRequest()
                        .authenticated())
                // The stateless API accepts bearer tokens only. Missing tokens must reach the 401 entry
                // point.
                .csrf(csrf -> csrf.ignoringRequestMatchers("/v1/**"))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(
                        errors -> errors.authenticationEntryPoint(entryPoint).accessDeniedHandler(denied))
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .authenticationConverter(request ->
                                preview.matches(request) || realtime.matches(request) ? null : bearer.convert(request))
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(converter))
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(denied))
                .build();
    }
}
