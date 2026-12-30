package fixture.realtime;

import comms.*;
import fixture.security.TestIssuer;
import java.util.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

public record RealtimeInstance(ConfigurableApplicationContext context, int port) implements AutoCloseable {
    public static RealtimeInstance start(
            String name, PostgreSQLContainer db, GenericContainer<?> valkey, TestIssuer issuer) {
        var args = new ArrayList<String>();
        PostgresTestConfiguration.properties(db).forEach((key, value) -> args.add("--" + key + "=" + value.get()));
        args.addAll(List.of(
                "--spring.application.name=" + name,
                "--server.port=0",
                "--spring.data.redis.port=" + valkey.getMappedPort(6379),
                "--spring.security.oauth2.resourceserver.jwt.issuer-uri=" + TestIssuer.ISSUER,
                "--spring.security.oauth2.resourceserver.jwt.jwk-set-uri=" + issuer.jwkSetUri(),
                "--comms.events.resubmission.cron=-",
                "--comms.rate-limits.policies.realtime-ticket.key=user",
                "--comms.rate-limits.policies.realtime-ticket.limits[0].capacity=30",
                "--comms.rate-limits.policies.realtime-ticket.limits[0].period=1m"));
        var ctx = new SpringApplicationBuilder(BackendApplication.class).run(args.toArray(String[]::new));
        return new RealtimeInstance(ctx, ctx.getEnvironment().getRequiredProperty("local.server.port", Integer.class));
    }

    public RealtimeClient open(String token) {
        var socket = new RealtimeClient(port, RealtimeClient.ticket(port, token));
        socket.ready();
        return socket;
    }

    public void close() {
        context.close();
    }
}
