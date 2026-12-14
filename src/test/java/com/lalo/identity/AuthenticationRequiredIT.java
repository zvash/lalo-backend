package com.lalo.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.lalo.PostgresTestConfiguration;
import fixture.security.TestIssuerConfiguration;
import fixture.web.ProbeConfiguration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "lalo.events.resubmission.cron=-")
@Import({PostgresTestConfiguration.class, TestIssuerConfiguration.class})
class AuthenticationRequiredIT {
    @Autowired
    RequestMappingHandlerMapping requestMappingHandlerMapping;

    @Test
    void onlyInvitationPreviewAllowsAnonymousRequests(@LocalServerPort int port) {
        var client = ProbeConfiguration.client(port);
        int checked = 0;
        for (var mapping : requestMappingHandlerMapping.getHandlerMethods().keySet()) {
            for (var path : mapping.getPatternValues()) {
                if (!path.startsWith("/v1/")) continue;
                var methods = mapping.getMethodsCondition().getMethods();
                assertThat(methods).as(path).isNotEmpty();
                for (var method : methods) {
                    var response = client.method(HttpMethod.valueOf(method.name()))
                            .uri(path.replaceAll("\\{[^}]+}", UUID.randomUUID().toString()))
                            .retrieve()
                            .toBodilessEntity();
                    assertThat(response.getStatusCode().value())
                            .as("%s %s", method, path)
                            .isEqualTo(
                                    method == org.springframework.web.bind.annotation.RequestMethod.GET
                                                    && path.equals("/v1/invitations/{token}")
                                            ? 404
                                            : 401);
                    checked++;
                }
            }
        }
        assertThat(checked).isGreaterThanOrEqualTo(2);
    }
}
