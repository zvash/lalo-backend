package fixture.identity;

import fixture.web.ProbeWebTest;
import java.lang.annotation.*;
import org.springframework.context.annotation.Import;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@ProbeWebTest
@Import(AccessProbeConfiguration.class)
public @interface AccessWebTest {}
