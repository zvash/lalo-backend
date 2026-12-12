package com.lalo.shared.internal.web;

import static fixture.web.ProblemAssertions.assertProblem;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import fixture.web.ProbeConfiguration;
import fixture.web.ProbeWebTest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@ProbeWebTest
class CursorPaginationIT {
    @LocalServerPort
    int port;

    @Test
    void followsCursorsThroughAllItemsExactlyOnce() {
        var ids = new ArrayList<Integer>();
        var page = page("?limit=100");
        for (int size : List.of(100, 100, 30)) {
            assertThat(page.get("items").size()).isEqualTo(size);
            page.get("items").forEach(item -> ids.add(item.get("id").asInt()));
            if (size == 100) {
                var cursor = page.get("nextCursor").asString();
                assertThat(cursor).matches("[A-Za-z0-9_-]{1,512}");
                page = page("?limit=100&cursor={cursor}", cursor);
            }
        }
        assertThat(page.get("nextCursor").isNull()).isTrue();
        assertThat(ids)
                .containsExactlyElementsOf(IntStream.rangeClosed(1, 230).boxed().toList());
    }

    @Test
    void defaultsToFiftyAndAllowsChangingTheLimitToOne() {
        var first = page("");
        assertThat(first.get("items").size()).isEqualTo(50);
        var next = page("?limit=1&cursor={cursor}", first.get("nextCursor").asString());
        assertThat(next.get("items").size()).isOne();
        assertThat(next.at("/items/0/id").asInt()).isEqualTo(51);
    }

    @ParameterizedTest
    @CsvSource({"0, MIN, Use 1 or more.", "101, MAX, Use 100 or less.", "abc, INVALID_FORMAT, Use the correct format."})
    void rejectsInvalidLimits(String limit, String reason, String message) {
        assertError("limit", limit, reason, message);
    }

    @Test
    void rejectsMalformedAndOversizedCursors() {
        assertError("cursor", "%%%", "INVALID_FORMAT", "Use the correct format.");
        assertError("cursor", "x".repeat(513), "INVALID_FORMAT", "Use the correct format.");
    }

    @ParameterizedTest
    @CsvSource({"2,idAsc,50", "1,idDesc,50", "1,idAsc,0", "1,idAsc,231"})
    void rejectsWrongVersionSortAndBounds(int version, String sort, int id) {
        var json = """
                {"version":%d,"sort":"%s","id":%d}""".formatted(version, sort, id);
        var cursor = Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(UTF_8));
        assertError("cursor", cursor, "INVALID_FORMAT", "Use the correct format.");
    }

    private void assertError(String field, String value, String reason, String message) {
        assertProblem(get("?" + field + "={value}", value), 400, """
                {"type":"https://docs.lalo.example/errors/validation-failed",
                 "title":"Some of the data is not valid.","status":400,"code":"VALIDATION_FAILED",
                 "detail":"Check the fields in the list.","instance":"/v1/probe/items",
                 "errors":[{"field":"%s","reason":"%s","message":"%s"}]}
                """.formatted(field, reason, message));
    }

    private JsonNode page(String query, Object... variables) {
        var response = get(query, variables);
        assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(200);
        return new JsonMapper().readTree(response.getBody());
    }

    private ResponseEntity<String> get(String query, Object... variables) {
        return ProbeConfiguration.client(port)
                .get()
                .uri("/v1/probe/items" + query, variables)
                .headers(headers -> headers.setBearerAuth("test-user"))
                .retrieve()
                .toEntity(String.class);
    }
}
