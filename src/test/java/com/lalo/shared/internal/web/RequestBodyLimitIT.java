package com.lalo.shared.internal.web;

import static fixture.web.ProblemAssertions.assertProblem;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import fixture.web.ProbeWebTest;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.json.JsonMapper;

@ProbeWebTest
class RequestBodyLimitIT {
    private static final String ECHO = "/v1/probe/echo";
    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";

    private enum Transfer {
        FIXED,
        CHUNKED
    }

    @LocalServerPort
    int port;

    @ParameterizedTest
    @EnumSource(Transfer.class)
    void acceptsExactly65536Bytes(Transfer transfer) throws Exception {
        var response = post(ECHO, jsonBytes(65_536), transfer, true);
        assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(200);
        assertThat(response.getBody()).isEqualTo("{\"bytes\":65536}");
    }

    @ParameterizedTest
    @CsvSource({
        "FIXED,   65537, true",
        "CHUNKED, 65537, true",
        "FIXED,   65537, false",
        "CHUNKED, 65537, false",
        "FIXED,   70000, false",
        "CHUNKED, 70000, false"
    })
    void rejectsOversizedBodiesBeforeAuthentication(Transfer transfer, int size, boolean authenticated)
            throws Exception {
        var response = post(ECHO, jsonBytes(size), transfer, authenticated);
        assertTooLarge(response);
    }

    @Test
    void alsoChecksOperationsRoutesBeforeRouting() throws Exception {
        assertTooLarge(post("/ops/v1/unknown", jsonBytes(65_537), Transfer.CHUNKED, false));
    }

    @Test
    void anonymousChunkedRequestAtTheLimitGetsTheUsualSecurityResponse() throws Exception {
        var control = post(ECHO, jsonBytes(4), Transfer.FIXED, false);
        var response = post(ECHO, jsonBytes(65_536), Transfer.CHUNKED, false);
        assertThat(control.getStatusCode().value()).isIn(401, 403);
        assertThat(response.getStatusCode()).isEqualTo(control.getStatusCode());
        assertThat(response.getBody()).isEqualTo(control.getBody());
    }

    @Test
    void mvcCanParseTheOriginalChunkedJson() throws Exception {
        var body = """
                {"name":"Café","memberIds":["0193a2c4-2222-7000-8000-0123456789ab"]}
                """;
        var response = post("/v1/probe/groups", body.getBytes(UTF_8), Transfer.CHUNKED, true);
        assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(201);
        assertThat(new JsonMapper().readTree(response.getBody()).get("name").asString())
                .isEqualTo("Café");
    }

    private static void assertTooLarge(ResponseEntity<String> response) {
        var trace = assertProblem(response, 413, """
                {"type":"https://docs.lalo.example/errors/payload-too-large","status":413,
                 "title":"The request is too large.","code":"PAYLOAD_TOO_LARGE"}
                """);
        assertThat(trace).isEqualTo(TRACE_ID);
        assertThat(response.getHeaders().containsHeader(HttpHeaders.WWW_AUTHENTICATE))
                .isFalse();
    }

    private static byte[] jsonBytes(int size) {
        // Two quotes and one two-byte character distinguish byte counts from character counts.
        return ("\"é" + "a".repeat(size - 4) + "\"").getBytes(UTF_8);
    }

    private ResponseEntity<String> post(String path, byte[] body, Transfer transfer, boolean authenticated)
            throws IOException, InterruptedException {
        var publisher =
                switch (transfer) {
                    case FIXED -> BodyPublishers.ofByteArray(body);
                    case CHUNKED -> BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(body));
                };
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .version(HttpClient.Version.HTTP_1_1)
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("traceparent", "00-" + TRACE_ID + "-00f067aa0ba902b7-01")
                .POST(publisher);
        if (path.equals("/v1/probe/groups")) {
            request.header("Idempotency-Key", UUID.randomUUID().toString());
        }
        if (authenticated) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer test-user");
        }
        try (var client = HttpClient.newHttpClient()) {
            var response = client.send(request.build(), BodyHandlers.ofString());
            return ResponseEntity.status(response.statusCode())
                    .headers(headers -> response.headers().map().forEach(headers::put))
                    .body(response.body());
        }
    }
}
