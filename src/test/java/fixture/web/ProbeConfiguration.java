package fixture.web;

import com.lalo.shared.ApiException;
import com.lalo.shared.CommonErrorCode;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.web.client.RestClient;

@TestConfiguration(proxyBeanMethods = false)
@Import(ProbeController.class)
public class ProbeConfiguration {
    @Bean
    JwtDecoder jwtDecoder() {
        return token -> {
            if (!token.startsWith("test-") || token.length() == 5) {
                throw new BadJwtException("private decoder message");
            }
            return Jwt.withTokenValue(token)
                    .header("alg", "none")
                    .subject(token.substring(5))
                    .build();
        };
    }

    @Bean
    FilterRegistrationBean<Filter> probeFailures() {
        var registration = new FilterRegistrationBean<Filter>((request, response, chain) -> {
            var http = (HttpServletResponse) response;
            switch (((HttpServletRequest) request).getRequestURI()) {
                case "/v1/probe/filter" -> throw new ApiException(CommonErrorCode.PAYLOAD_TOO_LARGE);
                case "/v1/probe/dispatch" -> http.sendError(404, "private dispatch message");
                case "/v1/probe/committed" -> {
                    http.getOutputStream().print("already sent");
                    http.flushBuffer();
                    throw new IllegalStateException("too late");
                }
                default -> chain.doFilter(request, response);
            }
        });
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 21);
        return registration;
    }

    public static RestClient client(int port) {
        return RestClient.builder()
                .baseUrl("http://127.0.0.1:" + port)
                .defaultStatusHandler(status -> status.isError(), (request, response) -> {})
                .build();
    }
}
