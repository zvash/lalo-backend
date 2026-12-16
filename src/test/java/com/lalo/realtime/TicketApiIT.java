package com.lalo.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import fixture.FreshLogging;
import fixture.realtime.ValkeyProbe;
import fixture.web.ProbeConfiguration;
import fixture.web.ProbeWebTest;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@ProbeWebTest
@ExtendWith({OutputCaptureExtension.class, FreshLogging.class})
@DirtiesContext
@TestPropertySource(properties = "logging.level.root=INFO")
class TicketApiIT {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final String PATH = "/v1/realtime/tickets";

    @Autowired
    StringRedisTemplate redis;

    @Test
    void issuesDifferentTicketsForTheSameIdempotencyKey(@LocalServerPort int port) {
        var client = ProbeConfiguration.client(port);
        var token = token();
        var user = body(
                        client.get()
                                .uri("/v1/me")
                                .headers(headers -> headers.setBearerAuth(token))
                                .retrieve()
                                .toEntity(String.class),
                        200)
                .path("userId")
                .asString();
        var idempotencyKey = UUID.randomUUID().toString();
        var first = checkTicket(client, token, idempotencyKey, user);
        var second = checkTicket(client, token, idempotencyKey, user);
        assertFalse(first.equals(second), "unique tickets for repeated requests");
    }

    @Test
    void rateLimitsEachUserSeparately(@LocalServerPort int port) {
        var client = ProbeConfiguration.client(port);
        var token = token();
        for (int i = 0; i < 10; i++) {
            assertThat(issue(client, PATH, token).getStatusCode().value()).isEqualTo(200);
        }
        var limited = issue(client, PATH, token);
        checkError(limited, 429, "RATE_LIMITED");
        assertThat(Integer.parseInt(limited.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)))
                .isBetween(1, 60);
        assertThat(issue(client, PATH, token()).getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void requiresAnAuthenticatedAccountWithVerifiedEmail(@LocalServerPort int port) {
        var client = ProbeConfiguration.client(port);
        checkError(issue(client, PATH, null), 401, "UNAUTHENTICATED");
        checkError(issue(client, PATH, "test-unverified-" + UUID.randomUUID()), 403, "EMAIL_NOT_VERIFIED");
    }

    @Test
    void keepsCredentialsOutOfProductionLogs(@LocalServerPort int port, CapturedOutput output) {
        checkLogs(port, output, true);
    }

    @Nested
    @ActiveProfiles("local")
    @TestPropertySource(properties = {"spring.docker.compose.enabled=false", "management.server.port=0"})
    class Local {
        @Test
        void keepsCredentialsOutOfLocalDebugLogs(@LocalServerPort int port, CapturedOutput output) {
            assertTrue(LoggerFactory.getLogger("com.lalo.realtime").isDebugEnabled(), "local DEBUG logging is enabled");
            checkLogs(port, output, false);
        }
    }

    private String checkTicket(RestClient client, String token, String idempotencyKey, String user) {
        var before = Instant.now();
        var response = client.post()
                .uri(PATH)
                .headers(headers -> headers.setBearerAuth(token))
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body("ignored body")
                .retrieve()
                .toEntity(String.class);
        var payload = body(response, 200);
        assertThat(payload.propertyNames()).containsExactlyInAnyOrder("ticket", "expiresAt");
        var ticket = payload.path("ticket").asString("");
        assertTrue(ticket.matches("[A-Za-z0-9_-]{43}"), "ticket shape");
        var expiry = payload.path("expiresAt").asString("");
        assertThat(expiry).endsWith("Z");
        assertThat(Instant.parse(expiry))
                .isBetween(before.plusSeconds(29), Instant.now().plusSeconds(30));
        var headers = response.getHeaders();
        assertThat(headers.getCacheControl()).isEqualTo("no-store");
        assertThat(headers.containsHeader(HttpHeaders.LOCATION)).isFalse();
        assertThat(headers.containsHeader("Idempotent-Replayed")).isFalse();
        var key = ValkeyProbe.ticketKey(ticket);
        assertThat(redis.getExpire(key, TimeUnit.MILLISECONDS)).isBetween(29_001L, 30_000L);
        assertThat(redis.opsForValue().get(key)).isEqualTo(user);
        assertFalse(Boolean.TRUE.equals(redis.hasKey("rt:ticket:{" + ticket + "}")), "no raw ticket key");
        return ticket;
    }

    private static void checkLogs(int port, CapturedOutput output, boolean structured) {
        var token = token();
        var query = UUID.randomUUID().toString();
        var ticket = body(issue(ProbeConfiguration.client(port), PATH + "?canary=" + query, token), 200)
                .path("ticket")
                .asString();
        var logs = output.getAll();
        assertTrue(logs.contains("Request completed") && logs.contains(PATH), "captured a ticket request");
        assertTrue(
                logs.contains(
                        structured
                                ? "\"level\":\"INFO\""
                                : " INFO com.lalo.shared.internal.logging.RequestLogFilter - "),
                "captured the configured log format");
        assertFalse(logs.contains(ticket) || logs.contains(token) || logs.contains(query), "logs contain credentials");
    }

    private static ResponseEntity<String> issue(RestClient client, String path, String token) {
        return client.post()
                .uri(path)
                .headers(headers -> {
                    if (token != null) headers.setBearerAuth(token);
                })
                .retrieve()
                .toEntity(String.class);
    }

    private static JsonNode body(ResponseEntity<String> response, int status) {
        assertThat(response.getStatusCode().value()).isEqualTo(status);
        return JSON.readTree(response.getBody());
    }

    private static void checkError(ResponseEntity<String> response, int status, String code) {
        var problem = body(response, status);
        assertThat(problem.path("code").asString()).isEqualTo(code);
        assertThat(problem.has("instance")).isFalse();
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
    }

    private static String token() {
        return "test-" + UUID.randomUUID();
    }
}
