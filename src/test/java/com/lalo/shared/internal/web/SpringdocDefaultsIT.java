package com.lalo.shared.internal.web;

import static fixture.web.ProblemAssertions.assertProblem;
import static org.mockito.BDDMockito.given;

import com.lalo.PostgresTestConfiguration;
import fixture.web.ProbeConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "lalo.api.problem-type-base=https://docs.lalo.example/errors/")
@Import(PostgresTestConfiguration.class)
class SpringdocDefaultsIT {
    private static final String NOT_FOUND = """
            {"type":"https://docs.lalo.example/errors/not-found","status":404,
             "title":"We could not find this.","code":"NOT_FOUND"}
            """;

    @MockitoBean
    JwtDecoder jwtDecoder;

    @Test
    void signedInUsersCannotLoadTheBundledSwaggerUiDirectly(@LocalServerPort int port) {
        given(jwtDecoder.decode("test"))
                .willReturn(Jwt.withTokenValue("test")
                        .header("alg", "none")
                        .subject("user")
                        .build());
        var response = ProbeConfiguration.client(port)
                .get()
                .uri("/webjars/swagger-ui/index.html")
                .headers(headers -> headers.setBearerAuth("test"))
                .retrieve()
                .toEntity(String.class);
        assertProblem(response, 404, NOT_FOUND);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/v3/api-docs",
                "/v3/api-docs.yaml",
                "/v3/api-docs/swagger-config",
                "/swagger-ui.html",
                "/swagger-ui/index.html"
            })
    void documentationIsUnavailableByDefault(String path, @LocalServerPort int port) {
        var response =
                ProbeConfiguration.client(port).get().uri(path).retrieve().toEntity(String.class);
        assertProblem(response, 404, NOT_FOUND);
    }
}
