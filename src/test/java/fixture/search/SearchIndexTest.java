package fixture.search;

import com.lalo.IsolatedPostgresTestConfiguration;
import com.lalo.OpenSearchTestConfiguration;
import com.lalo.ValkeyTestConfiguration;
import fixture.events.EventProbe;
import fixture.events.EventRows;
import fixture.identity.AccessProbeConfiguration;
import fixture.web.ProbeConfiguration;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** The whole backend with search indexing on, its own PostgreSQL and one OpenSearch node. Every class with this
 *  annotation shares one context, so use new organizations and never expect a fixed index version. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "lalo.search.indexing.enabled=true",
            "lalo.api.problem-type-base=https://docs.lalo.example/errors/"
        })
@org.springframework.test.context.bean.override.mockito.MockitoSpyBean(
        types = com.lalo.chat.internal.group.OrganizationExits.class)
@Import({
    com.lalo.chat.ExitCleanupHold.class,
    IsolatedPostgresTestConfiguration.class,
    ValkeyTestConfiguration.class,
    OpenSearchTestConfiguration.class,
    OperatorIssuerConfiguration.class,
    ProbeConfiguration.class,
    AccessProbeConfiguration.class,
    EventProbe.class,
    EventRows.class
})
public @interface SearchIndexTest {}
