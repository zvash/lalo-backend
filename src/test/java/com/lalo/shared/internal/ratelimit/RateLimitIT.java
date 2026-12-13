package com.lalo.shared.internal.ratelimit;

import static fixture.web.ProblemAssertions.assertProblem;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;

import com.lalo.identity.internal.store.IdentityLinkRepository;
import com.lalo.shared.ApiException;
import com.lalo.shared.CommonErrorCode;
import com.lalo.shared.RateLimiter;
import fixture.security.WhoAmIController;
import fixture.web.ProbeConfiguration;
import fixture.web.ProbeWebTest;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.web.client.RestClient;

@ProbeWebTest
@Import(WhoAmIController.class)
class RateLimitIT {
    private static final String LIMITED = "/v1/probe/limited";
    private static final String GROUPS = "/v1/probe/groups";
    private static final String GROUP = """
            {"name":"Release","memberIds":["0193a2c4-2222-7000-8000-0123456789ab"]}
            """;

    private final String user = UUID.randomUUID().toString();
    private RestClient client;

    @MockitoSpyBean
    IdentityLinkRepository links;

    @Autowired
    MeterRegistry meters;

    @BeforeEach
    void setUp(@LocalServerPort int port) {
        client = ProbeConfiguration.client(port);
    }

    @Test
    void returnsTheExactProblemAndSeparatesUsers() {
        for (int i = 0; i < 3; i++) {
            assertThat(get(user).getStatusCode().value()).isEqualTo(200);
        }
        var denied = get(user);
        assertProblem(denied, 429, """
                {"type":"https://docs.lalo.example/errors/rate-limited",
                 "title":"Too many requests. Wait and try again.","status":429,
                 "instance":"/v1/probe/limited","code":"RATE_LIMITED"}
                """);
        assertThat(Integer.parseInt(denied.getHeaders().getFirst("Retry-After")))
                .isBetween(1, 60);
        assertThat(get("other-" + user).getStatusCode().value()).isEqualTo(200);
        assertThat(get(UUID.randomUUID().toString()).getStatusCode().value()).isEqualTo(200);
        assertThat(meters.get("lalo.ratelimit.fallback").counter().count()).isZero();
    }

    @Test
    void renewedTokenSharesTheLaloBucketWithOneFindPerRequest(@Autowired StringRedisTemplate redis) {
        var id = client.get()
                .uri("/v1/probe/whoami")
                .headers(headers -> headers.setBearerAuth("test-" + user))
                .retrieve()
                .body(String.class);
        assertThat(UUID.fromString(id).toString()).isNotEqualTo(user);
        for (int i = 0; i < 4; i++) {
            clearInvocations(links);
            var response = get(i % 2 == 0 ? user : user + ".renewed");
            assertThat(response.getStatusCode().value()).isEqualTo(i < 3 ? 200 : 429);
            verify(links).find("https://issuer.example", user, user + "@probe.test");
            assertThat(redis.hasKey("lalo:rl:probe:" + id)).isTrue();
        }
    }

    @Test
    void twoInstancesShareOneExpiringBucket(
            @Autowired RateLimiter first,
            @Autowired RateLimitProperties settings,
            @Autowired LettuceConnectionFactory connections,
            @Autowired StringRedisTemplate redis) {
        var second = new RateLimitConfiguration().rateLimiter(settings, connections, meters);
        first.consume("probe", user, 1);
        second.consume("probe", user, 2);
        for (var limiter : new RateLimiter[] {first, second}) {
            assertThatThrownBy(() -> limiter.consume("probe", user, 1))
                    .isInstanceOfSatisfying(ApiException.class, error -> assertThat(error.errorCode())
                            .isEqualTo(CommonErrorCode.RATE_LIMITED));
        }
        assertThat(redis.getExpire("lalo:rl:probe:" + user, TimeUnit.MILLISECONDS))
                .isBetween(60_000L, 70_000L);
    }

    @Test
    void concurrentRequestsAcrossInstancesCannotSpendTheSameToken(
            @Autowired RateLimiter first,
            @Autowired RateLimitProperties settings,
            @Autowired LettuceConnectionFactory connections)
            throws Exception {
        var second = new RateLimitConfiguration().rateLimiter(settings, connections, meters);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var requests = Stream.generate(() -> List.of(first, second))
                    .limit(6)
                    .flatMap(List::stream)
                    .map(limiter -> pool.submit(() -> {
                        try {
                            limiter.consume("probe", user, 1);
                            return true;
                        } catch (ApiException denied) {
                            assertThat(denied.errorCode()).isEqualTo(CommonErrorCode.RATE_LIMITED);
                            return false;
                        }
                    }))
                    .toList();
            int accepted = 0;
            for (var request : requests) {
                if (request.get(5, TimeUnit.SECONDS)) {
                    accepted++;
                }
            }
            assertThat(accepted).isEqualTo(3);
        }
    }

    @Test
    void replayIsFreeAndRateLimitReleasesTheReservation() {
        String key = UUID.randomUUID().toString();
        var original = post(LIMITED, key, GROUP);
        assertThat(original.getStatusCode().value()).isEqualTo(201);
        assertThat(post(LIMITED, key, GROUP).getHeaders().getFirst("Idempotent-Replayed"))
                .isEqualTo("true");
        assertThat(get(user).getStatusCode().value()).isEqualTo(200);
        assertThat(get(user).getStatusCode().value()).isEqualTo(200);
        String next = UUID.randomUUID().toString();
        assertThat(post(LIMITED, next, GROUP).getStatusCode().value()).isEqualTo(429);
        assertThat(post(LIMITED, key, GROUP).getBody()).isEqualTo(original.getBody());
        // A retained reservation or a cached 429 would conflict with the new path.
        assertThat(post(GROUPS, next, GROUP).getStatusCode().value()).isEqualTo(201);
    }

    @Test
    @DisplayName("GRP-17: charge validated IDs once per new request, including repeated people")
    void countsRequestedPeopleAfterValidationAndSkipsReplays() {
        var group = post(GROUPS, UUID.randomUUID().toString(), GROUP);
        var path = group.getHeaders().getLocation().getPath() + "/members";
        var people = Stream.generate(UUID::randomUUID).limit(50).toList();
        assertThat(post(path, UUID.randomUUID().toString(), List.of(people.getFirst(), people.getFirst()))
                        .getStatusCode()
                        .value())
                .isEqualTo(400);
        for (int i = 0; i < 4; i++) {
            var key = UUID.randomUUID().toString();
            assertThat(post(path, key, people).getStatusCode().value()).isEqualTo(200);
            assertThat(post(path, key, people).getHeaders().getFirst("Idempotent-Replayed"))
                    .isEqualTo("true");
        }
        assertThat(post(path, UUID.randomUUID().toString(), people.subList(0, 1))
                        .getStatusCode()
                        .value())
                .isEqualTo(429);
    }

    private ResponseEntity<String> get(String subject) {
        return client.get()
                .uri(LIMITED)
                .headers(headers -> headers.setBearerAuth("test-" + subject))
                .retrieve()
                .toEntity(String.class);
    }

    private ResponseEntity<String> post(String path, String key, Object body) {
        return client.post()
                .uri(path)
                .headers(headers -> headers.setBearerAuth("test-" + user))
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .toEntity(String.class);
    }
}
