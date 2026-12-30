package fixture.security;

import com.lalo.PostgresTestConfiguration;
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
        properties = "lalo.api.problem-type-base=https://docs.lalo.example/errors/")
@Import({PostgresTestConfiguration.class, TestIssuerConfiguration.class})
public @interface IssuerWebTest {}
