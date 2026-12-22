package fixture.web;

import com.lalo.shared.ApiException;
import com.lalo.shared.CommonErrorCode;
import com.lalo.shared.WebOrder;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.PropertySource;
import org.springframework.core.Ordered;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.web.client.RestClient;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@TestConfiguration(proxyBeanMethods = false)
@PropertySource("classpath:probe.properties")
@Import({ProbeController.class, ProbeGroups.class})
public class ProbeConfiguration implements WebMvcConfigurer {
    // Shared tests use this stand-in. Identity tests use the real interceptor.
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
                    @Override
                    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                        if (request.getHeader("X-Probe-Deny") != null) {
                            throw new ApiException(CommonErrorCode.FORBIDDEN);
                        }
                        return true;
                    }
                })
                .order(WebOrder.PERMISSION);
    }

    @Bean
    @Primary
    JwtDecoder probeJwtDecoder() {
        return ProbeConfiguration::probeJwt;
    }

    public static Jwt probeJwt(String token) {
        if (!token.startsWith("test-") || token.length() == 5) {
            throw new BadJwtException("private decoder message");
        }
        boolean otherIssuer = token.startsWith("test-other-");
        String subject = token.substring(otherIssuer ? "test-other-".length() : "test-".length());
        // A second token for the same probe account.
        if (subject.endsWith(".renewed")) {
            subject = subject.substring(0, subject.length() - ".renewed".length());
        }
        return Jwt.withTokenValue(token)
                .header("alg", "none")
                .issuer(otherIssuer ? "https://other.example" : "https://issuer.example")
                .subject(subject)
                .issuedAt(java.time.Instant.now())
                .claim("typ", "Bearer")
                .claim("email", subject + (otherIssuer ? "@other.probe.test" : "@probe.test"))
                .claim("email_verified", !subject.startsWith("unverified-"))
                .claim("name", "Canary Name " + subject)
                .build();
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
        // The OpenSearch client brings Apache HttpClient, which RestClient would pick by itself. It retries 503 and
        // limits connections per host. Keep the JDK client.
        return RestClient.builder()
                .requestFactory(new JdkClientHttpRequestFactory())
                .baseUrl("http://127.0.0.1:" + port)
                .defaultStatusHandler(status -> status.isError(), (request, response) -> {})
                .build();
    }
}
