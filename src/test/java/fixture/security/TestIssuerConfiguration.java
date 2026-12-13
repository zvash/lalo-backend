package fixture.security;

import com.nimbusds.jose.JOSEException;
import java.io.IOException;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;

@TestConfiguration(proxyBeanMethods = false)
public class TestIssuerConfiguration {
    @Bean
    TestIssuer testIssuer() throws IOException, JOSEException {
        return new TestIssuer();
    }

    @Bean
    DynamicPropertyRegistrar issuerProperties(TestIssuer issuer) {
        return registry -> {
            registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> TestIssuer.ISSUER);
            registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri", issuer::jwkSetUri);
        };
    }
}
