package fixture.search;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jwt.JWTClaimsSet;
import fixture.security.TestIssuer;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;

/** A stand-in for realm lalo-ops with its own key. End users keep the probe tokens of ProbeConfiguration. */
@TestConfiguration(proxyBeanMethods = false)
public class OperatorIssuerConfiguration {
    static final String ISSUER = "https://keycloak.test/realms/lalo-ops";

    @Bean
    TestIssuer operatorIssuer() throws IOException, JOSEException {
        return new TestIssuer();
    }

    @Bean
    DynamicPropertyRegistrar operatorProperties(TestIssuer operatorIssuer) {
        return registry -> {
            registry.add("lalo.ops.issuer-uri", () -> ISSUER);
            registry.add("lalo.ops.jwk-set-uri", operatorIssuer::jwkSetUri);
        };
    }

    public static String operator(TestIssuer issuer, Consumer<JWTClaimsSet.Builder> change) {
        return issuer.token(claims -> {
            claims.issuer(ISSUER)
                    .audience("lalo-ops-api")
                    .subject("operator-1")
                    .claim("realm_access", Map.of("roles", List.of("lalo-operator")));
            change.accept(claims);
        });
    }
}
