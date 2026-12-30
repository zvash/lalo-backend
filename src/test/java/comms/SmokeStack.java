package comms;

import fixture.keycloak.DevKeycloak;
import java.util.Map;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.*;
import smoke.SmokeTarget;

@TestConfiguration(proxyBeanMethods = false)
class SmokeStack {
    @Bean
    Network smokeNetwork() {
        return Network.newNetwork();
    }

    @Bean
    GenericContainer<?> smokeMail(Network smokeNetwork) {
        return new GenericContainer<>(TestImages.MAILPIT)
                .withNetwork(smokeNetwork)
                .withNetworkAliases("mailpit")
                .withExposedPorts(1025, 8025);
    }

    @Bean
    GenericContainer<?> smokeRealm(Network smokeNetwork, GenericContainer<?> smokeMail) {
        return DevKeycloak.freshContainer().withNetwork(smokeNetwork).dependsOn(smokeMail);
    }

    @Bean
    Services services(GenericContainer<?> smokeRealm, GenericContainer<?> smokeMail) {
        return new Services(smokeRealm, smokeMail);
    }

    record Services(GenericContainer<?> realm, GenericContainer<?> mail) implements DynamicPropertyRegistrar {
        String issuer() {
            return "http://" + realm.getHost() + ":" + realm.getMappedPort(8080) + "/realms/comms";
        }

        @Override
        public void accept(org.springframework.test.context.DynamicPropertyRegistry registry) {
            registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", this::issuer);
            registry.add(
                    "spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                    () -> issuer() + "/protocol/openid-connect/certs");
            registry.add("spring.mail.host", mail::getHost);
            registry.add("spring.mail.port", () -> mail.getMappedPort(1025));
        }

        SmokeTarget target(int port, String tokens) {
            return SmokeTarget.from(Map.of(
                    "PRODUCT_NAME",
                    "Zebra",
                    "SMOKE_API",
                    "http://127.0.0.1:" + port,
                    "SMOKE_ISSUER",
                    issuer(),
                    "SMOKE_MAILBOX",
                    "mailpit:http://" + mail.getHost() + ":" + mail.getMappedPort(8025),
                    "SMOKE_TOKENS",
                    tokens));
        }
    }
}
