package fixture.isolation.leaky;

import fixture.web.ProbeConfiguration;
import java.util.Map;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.web.servlet.function.*;
import org.springframework.web.servlet.handler.SimpleUrlHandlerMapping;

@TestConfiguration(proxyBeanMethods = false)
@Import(LeakyTenantController.class)
public class LeakyIsolationConfiguration {
    @Bean
    SimpleUrlHandlerMapping hiddenUrlMapping() {
        return new SimpleUrlHandlerMapping(Map.of("/v1/hidden-url", new Object()), 1);
    }

    @Bean
    @Primary
    JwtDecoder decoder() {
        return ProbeConfiguration::probeJwt;
    }

    @Bean
    RouterFunction<ServerResponse> functionalFixture() {
        return RouterFunctions.route()
                .GET("/v1/functional", r -> ServerResponse.ok().build())
                .build();
    }
}
