package fixture.web;

import com.lalo.PostgresTestConfiguration;
import com.lalo.ValkeyTestConfiguration;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "springdoc.api-docs.enabled=true",
            "springdoc.packages-to-scan=com.lalo,fixture.web",
            "lalo.api.problem-type-base=https://docs.lalo.example/errors/"
        })
@Import({PostgresTestConfiguration.class, ValkeyTestConfiguration.class, ProbeConfiguration.class})
public @interface ProbeWebTest {}
