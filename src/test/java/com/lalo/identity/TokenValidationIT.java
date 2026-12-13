package com.lalo.identity;

import static fixture.web.ProblemAssertions.assertProblem;
import static org.assertj.core.api.Assertions.assertThat;

import com.lalo.PostgresTestConfiguration;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import fixture.security.TestIssuer;
import fixture.security.TestIssuerConfiguration;
import fixture.security.TokenProbeController;
import fixture.web.ProbeConfiguration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "lalo.api.problem-type-base=https://docs.lalo.example/errors/")
@Import({PostgresTestConfiguration.class, TestIssuerConfiguration.class, TokenProbeController.class})
@ExtendWith(OutputCaptureExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class TokenValidationIT {
    @Autowired
    TestIssuer issuer;

    @LocalServerPort
    int port;

    @Test
    @Order(1)
    @DisplayName("TRD 12.2 loads keys lazily, caches them and refreshes once on rotation")
    void rotatesKeys(CapturedOutput output) {
        assertThat(issuer.jwksRequests()).isZero();
        String first = issuer.token(c -> {});
        accept(first, output);
        accept(first, output);
        assertThat(issuer.jwksRequests()).isOne();
        issuer.rotate();
        accept(issuer.token(c -> {}), output);
        accept(first, output);
        assertThat(issuer.jwksRequests()).isEqualTo(2);
    }

    @Test
    @DisplayName("ID-09 checks the header and the access token type independently")
    void tokenKind(CapturedOutput output) {
        for (String type : List.of("ID", "Refresh", "bearer")) {
            reject(issuer.token(c -> c.claim("typ", type)), output);
        }
        reject(issuer.token(c -> c.claim("typ", null)), output);
        reject(issuer.token(c -> c.claim("typ", List.of("Bearer"))), output);
        reject(issuer.withHeaderType("ID"), output);
    }

    @Test
    @DisplayName("TRD 12.2 requires the exact issuer, API audience and subject")
    void identity(CapturedOutput output) {
        reject(issuer.token(c -> c.issuer(TestIssuer.ISSUER + "-ops")), output);
        reject(issuer.token(c -> c.issuer(TestIssuer.ISSUER + "/")), output);
        reject(issuer.token(c -> c.audience("lalo-web")), output);
        reject(issuer.token(c -> c.claim("aud", null)), output);
        reject(issuer.token(c -> c.subject(null)), output);
        reject(issuer.token(c -> c.subject(" ")), output);
        accept(issuer.token(c -> c.audience(List.of("lalo-web", "lalo-api"))), output);
    }

    @Test
    @DisplayName("TRD 12.2 checks required dates, their order and the allowed skew")
    void timestamps(CapturedOutput output) {
        Instant now = Instant.now();
        Date past = Date.from(now.minusSeconds(90));
        Date soon = Date.from(now.plusSeconds(10));
        reject(issuer.token(c -> c.issueTime(null).expirationTime(soon)), output);
        reject(issuer.token(c -> c.expirationTime(null)), output);
        reject(issuer.token(c -> c.issueTime(Date.from(now.plusSeconds(45)))), output);
        reject(issuer.token(c -> c.issueTime(soon).expirationTime(soon)), output);
        reject(issuer.token(c -> c.issueTime(soon).expirationTime(Date.from(now))), output);
        reject(issuer.token(c -> c.issueTime(past).expirationTime(Date.from(now.minusSeconds(45)))), output);
        reject(issuer.token(c -> c.notBeforeTime(Date.from(now.plusSeconds(45)))), output);
        accept(issuer.token(c -> c.issueTime(past).expirationTime(Date.from(now.minusSeconds(15)))), output);
        accept(issuer.token(c -> c.notBeforeTime(Date.from(now.plusSeconds(15)))), output);
    }

    @Test
    @DisplayName("ID-09 accepts only RS256 signatures from published keys")
    void signature(CapturedOutput output) throws JOSEException {
        reject(issuer.unsigned(c -> {}), output);
        for (var algorithm : List.of(JWSAlgorithm.HS256, JWSAlgorithm.RS512, JWSAlgorithm.ES256)) {
            reject(issuer.wrongAlgorithm(algorithm), output);
        }
        var unknown = new RSAKeyGenerator(2048).keyID("unknown").generate();
        reject(issuer.token(JWSAlgorithm.RS256, unknown, c -> {}), output);
        String[] parts = issuer.token(c -> {}).split("\\.");
        parts[1] = issuer.token(c -> c.subject("changed")).split("\\.")[1];
        reject(String.join(".", parts), output);
    }

    @Test
    @DisplayName("ID-09 rejects malformed and empty bearer tokens")
    void malformed(CapturedOutput output) {
        reject("abc.def", output);
        reject("", output);
    }

    private void accept(String token, CapturedOutput output) {
        assertThat(request(token, output).getStatusCode().value()).isEqualTo(204);
    }

    private void reject(String token, CapturedOutput output) {
        var response = request(token, output);
        assertProblem(response, 401, """
                {"type":"https://docs.lalo.example/errors/unauthenticated","status":401,
                 "title":"Sign in to continue.","code":"UNAUTHENTICATED"}
                """);
        assertThat(response.getHeaders().getFirst(HttpHeaders.WWW_AUTHENTICATE))
                .isEqualTo("Bearer error=\"invalid_token\"");
    }

    private ResponseEntity<String> request(String token, CapturedOutput output) {
        var response = ProbeConfiguration.client(port)
                .get()
                .uri("/v1/probe/token")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .retrieve()
                .toEntity(String.class);
        if (!token.isEmpty()) {
            assertThat(output.getAll()).doesNotContain(token);
        }
        return response;
    }
}
