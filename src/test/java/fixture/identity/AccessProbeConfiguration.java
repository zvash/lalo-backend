package fixture.identity;

import fixture.organizations.MembershipRows;
import fixture.security.WhoAmIController;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;

@TestConfiguration(proxyBeanMethods = false)
@Import({
    fixture.mail.MailTestConfiguration.class,
    MembershipRows.class,
    WhoAmIController.class,
    AccessProbeController.class,
    AccessProbeThings.class
})
public class AccessProbeConfiguration {}
