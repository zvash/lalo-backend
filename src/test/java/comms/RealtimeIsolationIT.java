package comms;

import static fixture.isolation.Actor.*;
import static org.assertj.core.api.Assertions.assertThat;

import fixture.isolation.*;
import fixture.mail.*;
import fixture.realtime.RealtimeClient;
import java.util.*;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.*;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({IsolatedPostgresTestConfiguration.class, IsolatedValkeyTestConfiguration.class, MailTestConfiguration.class})
@org.springframework.test.annotation.DirtiesContext
@Tag("isolation")
class RealtimeIsolationIT {
    @DynamicPropertySource
    static void keycloak(DynamicPropertyRegistry registry) {
        IsolationSuitesIT.keycloak(registry);
    }

    @Test
    void privateDelivery(
            @LocalServerPort int port, @Autowired ControlledMailSender mail, @Autowired PostgreSQLContainer db)
            throws Exception {
        var tokens = TokenSource.keycloak();
        var http = new IsolationClient(port, tokens);
        var w = new TenantWorld(http, new StateDigest(db, mail));
        w.join(OLIVIA, w.a, MEHMET, "MEMBER");
        w.join(OLIVIA, w.a, SARA, "MEMBER");
        var a = w.direct(AHMED, w.a, MEHMET);
        var b = w.direct(AHMED, w.b, MEHMET);
        var privateDm = w.direct(OLIVIA, w.a, INES);
        w.state.drain();
        try (var shared = new RealtimeClient(
                        port,
                        RealtimeClient.ticket(port, tokens.token(MEHMET)),
                        "Authorization",
                        "Bearer " + tokens.token(OLIVIA),
                        "Cookie",
                        "session=" + tokens.token(OLIVIA));
                var outsider = new RealtimeClient(port, RealtimeClient.ticket(port, tokens.token(GUS)));
                var member = new RealtimeClient(port, RealtimeClient.ticket(port, tokens.token(SARA)));
                var owner = new RealtimeClient(port, RealtimeClient.ticket(port, tokens.token(OLIVIA)))) {
            assertThat(shared.ready().size()).isEqualTo(2);
            outsider.ready();
            member.ready();
            owner.ready();
            post(http, AHMED, w.a, a);
            shared.next("message.created");
            post(http, AHMED, w.b, b);
            shared.next("message.created");
            http.send(MEHMET, "POST", "/v1/workspaces/" + w.a + "/leave", null).expect(204);
            http.send(OLIVIA, "DELETE", "/v1/workspaces/" + w.a + "/members/" + w.id(SARA), null)
                    .expect(204);
            for (var socket : List.of(shared, member))
                assertThat(socket.next("membership.removed").get("workspaceId").asString())
                        .isEqualTo(w.a);
            post(http, OLIVIA, w.a, privateDm);
            owner.next("message.created");
            post(http, AHMED, w.b, b);
            assertThat(shared.next("message.created").get("workspaceId").asString())
                    .isEqualTo(w.b);
            for (var socket : List.of(shared, member, outsider, owner)) socket.quiet();
        }
    }

    private void post(IsolationClient http, Actor actor, String org, String dm) {
        http.send(
                        actor,
                        "POST",
                        "/v1/workspaces/" + org + "/conversations/" + dm + "/messages",
                        Map.of("clientMessageId", UUID.randomUUID(), "text", "private"))
                .expect(201);
    }
}
