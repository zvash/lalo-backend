package fixture.identity;

import fixture.security.WhoAmIController;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;

@TestConfiguration(proxyBeanMethods = false)
@Import({WhoAmIController.class, AccessProbeController.class, AccessProbeThings.class})
public class AccessProbeConfiguration {
    @Bean
    @Primary
    TestMemberships memberships() {
        return new TestMemberships();
    }
}
