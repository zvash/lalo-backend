package com.lalo.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.lalo.search.internal.index.*;
import com.lalo.search.internal.rebuild.RebuildJob;
import fixture.search.OperatorIssuerConfiguration;
import fixture.security.TestIssuer;
import fixture.web.ProbeConfiguration;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;

class OperationsRebuildIT extends SearchFixture {
    @Autowired
    TestIssuer operators;

    @Autowired
    RebuildJob rebuild;

    @BeforeEach
    @AfterEach
    void finishOpenRebuilds() {
        rebuild.run();
    }

    private ResponseEntity<String> post(String token, String name) {
        return ProbeConfiguration.client(port)
                .post()
                .uri("/ops/v1/search/indexes/" + name + "/rebuild")
                .headers(headers -> headers.setBearerAuth(token))
                .retrieve()
                .toEntity(String.class);
    }

    private JsonNode start(String name) {
        return body(post(OperatorIssuerConfiguration.operator(operators, claims -> {}), name), 202);
    }

    @Test
    @DisplayName("TRD 11.4: the endpoint starts one rebuild, and a repeated request returns the same one")
    void startsOnce() {
        int before = state(IndexKind.MESSAGES).currentVersion();
        for (int i = 0; i < 2; i++) {
            var running = start("messages");
            assertThat(running.get("index").asString()).isEqualTo("messages");
            assertThat(running.get("status").asString()).isEqualTo("RUNNING");
            assertThat(running.get("currentVersion").asInt()).isEqualTo(before);
            assertThat(running.get("targetVersion").asInt()).isEqualTo(before + 1);
        }
        rebuild.run();
        assertThat(state(IndexKind.MESSAGES).currentVersion()).isEqualTo(before + 1);
    }

    @Test
    @DisplayName("TRD 9.2, 12.1: only a lalo-ops access token with the operator role may start a rebuild")
    void operatorTokensOnly() {
        var wrong = Map.of(
                "end user", a.token,
                "issuer", OperatorIssuerConfiguration.operator(operators, c -> c.issuer(TestIssuer.ISSUER)),
                "audience", OperatorIssuerConfiguration.operator(operators, c -> c.audience("grafana")),
                "ID token", OperatorIssuerConfiguration.operator(operators, c -> c.claim("typ", "ID")));
        wrong.forEach((name, token) -> assertThat(
                        post(token, "messages").getStatusCode().value())
                .as(name)
                .isEqualTo(401));
        for (var roles : List.of(Map.of("roles", List.of("grafana-admin")), Map.of(), "lalo-operator"))
            assertThat(post(
                                    OperatorIssuerConfiguration.operator(
                                            operators, c -> c.claim("realm_access", roles)),
                                    "messages")
                            .getStatusCode()
                            .value())
                    .isEqualTo(403);
        assertThat(post(OperatorIssuerConfiguration.operator(operators, c -> {}), "unknown")
                        .getStatusCode()
                        .value())
                .isEqualTo(404);
        assertThat(lifecycle.all()).allMatch(state -> state.status() != RebuildStatus.RUNNING);
    }
}
