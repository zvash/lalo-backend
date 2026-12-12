package com.lalo.shared.internal.idempotency;

import static fixture.web.ProblemAssertions.assertProblem;
import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.http.MediaType.APPLICATION_JSON;

import com.lalo.shared.ApiException;
import com.lalo.shared.CommonErrorCode;
import com.lalo.shared.internal.idempotency.Reservation.Done;
import com.lalo.shared.internal.idempotency.Reservation.Reserved;
import fixture.web.ProbeConfiguration;
import fixture.web.ProbeGroups;
import fixture.web.ProbeWebTest;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

@ProbeWebTest
class IdempotencyIT {
    private static final String GROUPS = "/v1/probe/groups";
    private static final String BODY = """
            {"name":"Release","memberIds":["0193a2c4-2222-7000-8000-0123456789ab"]}
            """;
    private static final String REPLAY = "Idempotent-Replayed";
    private static final String REUSED = """
            {"type":"https://docs.lalo.example/errors/idempotency-key-reused",
             "title":"This key was already used for a different request.","status":422,
             "instance":"/v1/probe/groups","code":"IDEMPOTENCY_KEY_REUSED"}
            """;

    @Autowired
    ProbeGroups groups;

    @Autowired
    StringRedisTemplate redis;

    @Autowired
    IdempotencyStore store;

    private final String key = UUID.randomUUID().toString();
    private RestClient client;
    private int before;

    @BeforeEach
    void setUp(@LocalServerPort int port) {
        client = ProbeConfiguration.client(port);
        before = groups.calls();
    }

    private RestClient.RequestBodySpec post(String path, String token, String... keys) {
        var request = client.post()
                .uri(path)
                .headers(headers -> headers.setBearerAuth(token))
                .contentType(APPLICATION_JSON);
        for (String value : keys) {
            request.header("Idempotency-Key", value);
        }
        return request;
    }

    private ResponseEntity<String> create(String body) {
        return post(GROUPS, "test-user", key).body(body).retrieve().toEntity(String.class);
    }

    @Test
    void replaysTheCreatedResourceWithOnlySafeHeadersFor24Hours() {
        var original = create(BODY);
        assertThat(original.getStatusCode().value()).as(original.getBody()).isEqualTo(201);
        assertThat(original.getHeaders().containsHeader(REPLAY)).isFalse();
        assertThat(original.getHeaders().containsHeader("Set-Cookie")).isTrue();
        var retry = post(GROUPS, "test-user", key.toUpperCase())
                .body(BODY)
                .retrieve()
                .toEntity(String.class);
        assertThat(retry.getStatusCode()).isEqualTo(original.getStatusCode());
        assertThat(retry.getBody()).isEqualTo(original.getBody());
        assertThat(retry.getHeaders().getContentType()).isEqualTo(APPLICATION_JSON);
        assertThat(retry.getHeaders().getLocation())
                .isEqualTo(original.getHeaders().getLocation());
        assertThat(retry.getHeaders().getFirst(REPLAY)).isEqualTo("true");
        for (String header : new String[] {"Set-Cookie", "Authorization", "X-Trace-Id"}) {
            assertThat(retry.getHeaders().containsHeader(header)).as(header).isFalse();
        }
        assertThat(groups.calls()).isEqualTo(before + 1);

        var stored = IdempotencyKey.storeKey("https://issuer.example", "user", UUID.fromString(key));
        assertThat(redis.getExpire(stored, MILLISECONDS))
                .isBetween(
                        Duration.ofMinutes(1439).toMillis(),
                        Duration.ofHours(24).toMillis());
        assertThat(redis.opsForValue().get(stored)).doesNotContain("Release", "one-time", "private", "original", key);
    }

    @Test
    @DisplayName("NFR-13: reject a changed body, query or content type with the exact key reuse problem")
    void fingerprintsTheOriginalBytesAndRequestMetadata() {
        assertThat(create(BODY).getStatusCode().value()).isEqualTo(201);
        assertProblem(create(BODY + " "), 422, REUSED);
        assertProblem(
                post(GROUPS + "?mode=other", "test-user", key)
                        .body(BODY)
                        .retrieve()
                        .toEntity(String.class),
                422,
                REUSED);
        assertProblem(
                post(GROUPS, "test-user", key)
                        .contentType(MediaType.valueOf("application/json;charset=UTF-8"))
                        .body(BODY)
                        .retrieve()
                        .toEntity(String.class),
                422,
                REUSED);
        assertThat(create(BODY).getHeaders().getFirst(REPLAY)).isEqualTo("true");
        assertThat(groups.calls()).isEqualTo(before + 1);
    }

    @Test
    void rejectsMatchingAndConflictingRetriesDuringTheLease() throws Exception {
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        groups.onNextCall(() -> {
            started.countDown();
            try {
                assertThat(release.await(10, SECONDS)).isTrue();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(interrupted);
            }
        });
        var first = CompletableFuture.supplyAsync(() -> create(BODY));
        try {
            assertThat(started.await(5, SECONDS)).isTrue();
            var retry = create(BODY);
            assertProblem(retry, 409, """
                    {"type":"https://docs.lalo.example/errors/idempotency-key-in-use",
                     "title":"A request with this key is still running.","status":409,
                     "instance":"/v1/probe/groups","code":"IDEMPOTENCY_KEY_IN_USE"}
                    """);
            assertThat(retry.getHeaders().getFirst("Retry-After")).isEqualTo("1");
            assertProblem(create(BODY + " "), 422, REUSED);
        } finally {
            release.countDown();
        }
        assertThat(first.get(5, SECONDS).getStatusCode().value()).isEqualTo(201);
        assertThat(groups.calls()).isEqualTo(before + 1);
    }

    @Test
    void scopesTheKeyToBothIssuerAndSubject() {
        for (String token : new String[] {"test-user", "test-other-user", "test-another"}) {
            var response = post(GROUPS, token, key).body(BODY).retrieve().toEntity(String.class);
            assertThat(response.getStatusCode().value()).isEqualTo(201);
            assertThat(response.getHeaders().containsHeader(REPLAY)).isFalse();
        }
        assertThat(groups.calls()).isEqualTo(before + 3);
    }

    @Test
    void rejectsMissingDuplicateAndMalformedHeaders() {
        assertKeyError("NOT_NULL", "Enter a value.");
        for (String value : new String[] {"abc", "1-1-1-1-1", key.replace("-", ""), key + "," + key}) {
            assertKeyError("INVALID_FORMAT", "Use the correct format.", value);
        }
        assertKeyError("INVALID_FORMAT", "Use the correct format.", key, key);
        assertThat(groups.calls()).isEqualTo(before);
    }

    private void assertKeyError(String reason, String message, String... keys) {
        assertProblem(post(GROUPS, "test-user", keys).body(BODY).retrieve().toEntity(String.class), 400, """
                {"type":"https://docs.lalo.example/errors/validation-failed",
                 "title":"Some of the data is not valid.","status":400,"code":"VALIDATION_FAILED",
                 "detail":"Check the fields in the list.","instance":"/v1/probe/groups",
                 "errors":[{"field":"Idempotency-Key","reason":"%s","message":"%s"}]}
                """.formatted(
                        reason, message));
    }

    @Test
    void ignoresEvenAnInvalidHeaderOnOptedOutPosts() {
        var response =
                post("/v1/probe/echo", "test-user", "bad").body("{}").retrieve().toEntity(String.class);
        assertThat(response.getBody()).isEqualTo("{\"bytes\":2}");
        assertThat(response.getHeaders().containsHeader(REPLAY)).isFalse();
    }

    @Test
    void replaysValidationWithTheCurrentTrace() {
        var invalid = BODY.replace("Release", "");
        var problem = """
                {"type":"https://docs.lalo.example/errors/validation-failed",
                 "title":"Some of the data is not valid.","status":400,"code":"VALIDATION_FAILED",
                 "detail":"Check the fields in the list.","instance":"/v1/probe/groups",
                 "errors":[{"field":"name","reason":"NOT_BLANK","message":"Enter a value."}]}
                """;
        var firstTrace = assertProblem(create(invalid), 400, problem);
        var retry = create(invalid);
        assertThat(assertProblem(retry, 400, problem)).isNotEqualTo(firstTrace);
        assertThat(retry.getHeaders().getFirst(REPLAY)).isEqualTo("true");
        assertThat(groups.calls()).isEqualTo(before);
    }

    @Test
    void checksPermissionBeforeReservationAndReplay() {
        var stored = IdempotencyKey.storeKey("https://issuer.example", "user", UUID.fromString(key));
        assertThat(deniedRequest().getStatusCode().value()).isEqualTo(403);
        assertThat(redis.hasKey(stored)).isFalse();
        var original = create(BODY);
        assertThat(original.getStatusCode().value()).isEqualTo(201);
        var denied = deniedRequest();
        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        assertThat(denied.getHeaders().containsHeader(REPLAY)).isFalse();
        var replay = create(BODY);
        assertThat(replay.getHeaders().getFirst(REPLAY)).isEqualTo("true");
        assertThat(replay.getBody()).isEqualTo(original.getBody());
        assertThat(groups.calls()).isEqualTo(before + 1);
    }

    private ResponseEntity<String> deniedRequest() {
        return post(GROUPS, "test-user", key)
                .header("X-Probe-Deny", "true")
                .body(BODY)
                .retrieve()
                .toEntity(String.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {404, 422, 500})
    void releasesAfterStateDependentErrorsAndFailures(int status) {
        groups.onNextCall(() -> {
            throw switch (status) {
                case 404 -> new ApiException(CommonErrorCode.NOT_FOUND);
                case 422 -> new ApiException(CommonErrorCode.IDEMPOTENCY_KEY_REUSED);
                default -> new IllegalStateException();
            };
        });
        assertThat(create(BODY).getStatusCode().value()).isEqualTo(status);
        assertThat(create(BODY).getStatusCode().value()).isEqualTo(201);
        assertThat(groups.calls()).isEqualTo(before + 2);
    }

    @Test
    @DisplayName("GRP-08: removal blocks both create and add-member replays without revealing the group")
    void rechecksAccessToReturnedAndTargetGroups() {
        var token = "test-" + UUID.randomUUID();
        var location = post(GROUPS, token, key)
                .body(BODY)
                .retrieve()
                .toEntity(String.class)
                .getHeaders()
                .getLocation()
                .getPath();
        var id = UUID.fromString(location.substring(location.lastIndexOf('/') + 1));
        var target = location + "/members";
        var addKey = UUID.randomUUID().toString();
        var members = "[\"" + UUID.randomUUID() + "\"]";
        var added = post(target, token, addKey).body(members).retrieve().toEntity(String.class);
        assertThat(added.getStatusCode().value()).isEqualTo(200);
        var other = GROUPS + "/" + UUID.randomUUID() + "/members";
        assertProblem(
                post(other, token, addKey).body(members).retrieve().toEntity(String.class),
                422,
                REUSED.replace(GROUPS, other));
        groups.removeCreator(id);
        assertDenied(post(GROUPS, token, key).body(BODY).retrieve().toEntity(String.class), GROUPS);
        assertDenied(post(target, token, addKey).body(members).retrieve().toEntity(String.class), target);
        assertThat(groups.calls()).isEqualTo(before + 2);
    }

    private static void assertDenied(ResponseEntity<String> denied, String path) {
        assertProblem(denied, 404, """
                {"type":"https://docs.lalo.example/errors/conversation-not-found",
                 "title":"We could not find this conversation.","status":404,
                 "instance":"%s","code":"CONVERSATION_NOT_FOUND"}
                """.formatted(path));
        assertThat(denied.getHeaders().getLocation()).isNull();
        assertThat(denied.getHeaders().containsHeader(REPLAY)).isFalse();
    }

    @Test
    void expiredOwnerCannotReleaseOrOverwriteANewerResult() {
        var name = "lalo:idem:test:" + key;
        var old = (Reserved) store.reserve(name, "same");
        assertThat(redis.getExpire(name, MILLISECONDS)).isBetween(55000L, 60000L);
        redis.expire(name, Duration.ofMillis(1));
        await().atMost(Duration.ofSeconds(2)).until(() -> !redis.hasKey(name));
        var newer = (Reserved) store.reserve(name, "same");
        store.finish(old, null);
        assertThat(store.reserve(name, "same")).isInstanceOf(Reservation.Running.class);
        store.finish(newer, new Done("same", 201, null, "/new", new byte[0]));
        store.finish(old, new Done("same", 201, null, "/old", new byte[0]));
        store.finish(old, null);
        assertThat(((Done) store.reserve(name, "same")).location()).isEqualTo("/new");
    }
}
