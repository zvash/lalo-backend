package comms.identity;

import static fixture.web.ProblemAssertions.assertProblem;

import comms.PostgresTestConfiguration;
import fixture.web.ProbeConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@ApplicationModuleTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestConfiguration.class)
@TestPropertySource(properties = "comms.api.problem-type-base=https://api.app.example/problems/")
class IdentityWebModuleIT {
    @MockitoBean
    JwtDecoder jwtDecoder;

    @Test
    void identityUsesSharedProblemDetailsWithoutImportingSharedConfiguration(@LocalServerPort int port) {
        var response = ProbeConfiguration.client(port)
                .get()
                .uri("/v1/private")
                .retrieve()
                .toEntity(String.class);
        assertProblem(response, 401, """
                {"type":"https://api.app.example/problems/unauthenticated","status":401,
                 "title":"Sign in to continue.","code":"UNAUTHENTICATED"}
                """);
    }
}
