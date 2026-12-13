package com.lalo.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.lalo.PostgresTestConfiguration;
import fixture.security.ProvisioningGate;
import fixture.security.TestIssuer;
import fixture.security.TestIssuerConfiguration;
import fixture.security.WhoAmIController;
import fixture.web.ProbeConfiguration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"lalo.api.problem-type-base=https://docs.lalo.example/errors/", "lalo.events.resubmission.cron=-"
        })
@Import({PostgresTestConfiguration.class, TestIssuerConfiguration.class, WhoAmIController.class, ProvisioningGate.class
})
abstract class AccountHttpTestSupport {
    @Autowired
    TestIssuer issuer;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    ProvisioningGate gate;

    @LocalServerPort
    int port;

    final String subject = UUID.randomUUID().toString();
    final String email = subject + "@example.test";

    String token() {
        return issuer.token(c -> c.subject(subject).claim("email", email).claim("locale", "fa-ir"));
    }

    ResponseEntity<String> get(String token) {
        return ProbeConfiguration.client(port)
                .get()
                .uri("/v1/probe/whoami")
                .headers(h -> h.setBearerAuth(token))
                .retrieve()
                .toEntity(String.class);
    }

    UUID success(ResponseEntity<String> response) {
        assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(200);
        return UUID.fromString(response.getBody());
    }

    int links(String sub) {
        return jdbc.sql("select count(*) from iam.identity_link where issuer=? and subject=?")
                .params(TestIssuer.ISSUER, sub)
                .query(Integer.class)
                .single();
    }

    int profiles() {
        return jdbc.sql("select count(*) from org.user_profile where email=?")
                .param(email)
                .query(Integer.class)
                .single();
    }
}
