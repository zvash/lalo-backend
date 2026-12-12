package com.lalo.shared.internal.web;

import static fixture.web.ProblemAssertions.assertProblem;
import static org.assertj.core.api.Assertions.assertThat;

import fixture.web.ProbeConfiguration;
import fixture.web.ProbeWebTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.json.JsonMapper;

@ProbeWebTest
class TextNormalizationIT {
    @LocalServerPort
    int port;

    @Test
    void returnsTheNormalizedName() {
        assertCreated("  Re\u0301lease\u0000 ", "Rélease");
    }

    @Test
    @DisplayName("GRP-02 applies the 80 code point limit after trimming and NFC")
    void validatesTheNormalizedLength() {
        var emoji = "😀".repeat(79);
        assertCreated("  " + emoji + "e\u0301  ", emoji + "é");
        assertNameError("😀".repeat(81), "SIZE", "Use 80 characters or fewer.");
    }

    @Test
    void rejectsNamesThatBecomeBlank() {
        assertNameError(" \u0007 ", "NOT_BLANK", "Enter a value.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"\u2028Group", "Group\u2029", "One\u2028Two", "One\u2029Two"})
    void rejectsLineAndParagraphSeparatorsAnywhere(String name) {
        assertNameError(name, "PATTERN", "Use the correct format.");
    }

    private void assertCreated(String name, String expected) {
        var response = createGroup(name);
        assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(201);
        assertThat(new JsonMapper().readTree(response.getBody()).get("name").asString())
                .isEqualTo(expected);
    }

    private void assertNameError(String name, String reason, String message) {
        assertProblem(createGroup(name), 400, """
                {"type":"https://docs.lalo.example/errors/validation-failed",
                 "title":"Some of the data is not valid.","status":400,"code":"VALIDATION_FAILED",
                 "detail":"Check the fields in the list.","instance":"/v1/probe/groups",
                 "errors":[{"field":"name","reason":"%s","message":"%s"}]}
                """.formatted(reason, message));
    }

    private ResponseEntity<String> createGroup(String name) {
        return ProbeConfiguration.client(port)
                .post()
                .uri("/v1/probe/groups")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .headers(headers -> headers.setBearerAuth("test-user"))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("name", name, "memberIds", List.of(UUID.randomUUID())))
                .retrieve()
                .toEntity(String.class);
    }
}
