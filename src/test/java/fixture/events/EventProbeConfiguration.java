package fixture.events;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;

@TestConfiguration(proxyBeanMethods = false)
@Import({ProbeListener.class, EventProbe.class, EventRows.class})
public class EventProbeConfiguration {}
