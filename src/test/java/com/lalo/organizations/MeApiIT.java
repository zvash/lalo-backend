package com.lalo.organizations;

import static fixture.web.ProblemAssertions.assertProblem;
import static org.assertj.core.api.Assertions.assertThat;

import com.lalo.PostgresTestConfiguration;
import fixture.security.TestIssuer;
import fixture.security.TestIssuerConfiguration;
import fixture.web.ProbeConfiguration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"lalo.api.problem-type-base=https://docs.lalo.example/errors/", "lalo.events.resubmission.cron=-"
        })
@Import({PostgresTestConfiguration.class, TestIssuerConfiguration.class})
class MeApiIT {
    private static final JsonMapper JSON = new JsonMapper();
    private final String subject = UUID.randomUUID().toString();
    private final String email = subject + "@example.test";

    @Autowired
    TestIssuer issuer;

    @Autowired
    JdbcClient jdbc;

    private RestClient client;
    private String token;

    @BeforeEach
    void setup(@LocalServerPort int port) {
        client = ProbeConfiguration.client(port);
        token = issuer.token(c -> c.subject(subject).claim("email", email));
    }

    @Test
    void firstGetCreatesOneStableProfile() {
        var first = success(get(token));
        var id = UUID.fromString(first.get("userId").asString());
        assertThat(first).isEqualTo(JSON.readTree("""
            {"userId":"%s","email":"%s","fullName":"Test User","displayName":"Test User","timeZone":"UTC","locale":"en","memberships":[]}
            """.formatted(id, email)));
        assertThat(success(get(token))).isEqualTo(first);
    }

    @Test
    void patchNormalizesAndPersistsAllFields() {
        var profile = success(get(token));
        var before = updatedAt();
        var display = "😀".repeat(100);
        var changed = success(patch("""
            {"fullName":" Jose\u0301 ","displayName":"%s","timeZone":"Asia/Tehran","locale":"zh-hant-tw"}
            """.formatted(display)));
        profile.put("fullName", "José")
                .put("displayName", display)
                .put("timeZone", "Asia/Tehran")
                .put("locale", "zh-Hant-TW");
        assertThat(changed).isEqualTo(profile);
        assertThat(success(get(token))).isEqualTo(profile);
        assertThat(updatedAt()).isAfter(before);
        profile.put("timeZone", "UTC").put("displayName", "New");
        assertThat(success(patch("""
            {"email":"other@example.test","fullName":null,"displayName":"New","timeZone":"UTC","extra":1}
            """))).isEqualTo(profile);
        assertThat(success(get(token))).isEqualTo(profile);
    }

    @Test
    void ineffectivePatchesLeaveTheTimestampAlone() {
        var first = success(get(token));
        var before = updatedAt();
        for (String body : List.of(
                "{}",
                "{\"fullName\":null}",
                "{\"displayName\":\" Test User \"}",
                "{\"locale\":\"EN\"}",
                "{\"unknown\":42}",
                "{\"email\":\"ignored@example.test\"}")) {
            assertThat(success(patch(body))).isEqualTo(first);
            assertThat(updatedAt()).isEqualTo(before);
        }
    }

    @Test
    void validatesNamesAndSortsErrorsWithoutEchoingInput() {
        invalid("fullName", "  ", "NOT_BLANK", "Enter a value.");
        invalid("displayName", "😀".repeat(101), "SIZE", "Use 100 characters or fewer.");
        invalid("fullName", "private\u2028name", "PATTERN", "Use the correct format.");
        validation(patch("""
            {"timeZone":"Mars/Base","displayName":" "}
            """), """
            {"field":"displayName","reason":"NOT_BLANK","message":"Enter a value."},
            {"field":"timeZone","reason":"INVALID_FORMAT","message":"Use the correct format."}
            """);
    }

    @Test
    void checksZonesAndBothLanguageTagLengthLimits() {
        for (var zone : List.of("Mars/Base", "+03:30", "UTC+03:30", "Z")) {
            invalid("timeZone", zone, "INVALID_FORMAT", "Use the correct format.");
        }
        var limit = "en-x-12345678-12345678-12345678-123";
        assertThat(success(patch(JSON.writeValueAsString(Map.of("locale", limit))))
                        .get("locale")
                        .asString())
                .isEqualTo(limit);
        // The last tag grows from 35 to 39 characters when Java adds the und language.
        for (var tag : List.of("not a tag!", limit + "4", "x-12345678-1234567-lvariant-abcde-a")) {
            invalid("locale", tag, "INVALID_FORMAT", "Use the correct format.");
        }
    }

    @Test
    void requiresJsonAndVerifiedIdentity() {
        assertThat(client.patch()
                        .uri("/v1/me")
                        .headers(h -> h.setBearerAuth(token))
                        .contentType(MediaType.TEXT_PLAIN)
                        .body("{}")
                        .retrieve()
                        .toBodilessEntity()
                        .getStatusCode()
                        .value())
                .isEqualTo(415);
        assertProblem(
                get(issuer.token(c -> c.subject(subject).claim("email", email).claim("email_verified", false))),
                403,
                """
            {"type":"https://docs.lalo.example/errors/email-not-verified","title":"Verify your email address first.","status":403,"code":"EMAIL_NOT_VERIFIED"}
            """);
        success(get(token));
        assertProblem(get(issuer.token(c -> c.subject("other-" + subject).claim("email", email))), 409, """
            {"type":"https://docs.lalo.example/errors/profile-email-conflict","title":"We could not set up your profile. Contact support.","status":409,"code":"PROFILE_EMAIL_CONFLICT"}
            """);
    }

    private void invalid(String field, String value, String reason, String message) {
        validation(patch(JSON.writeValueAsString(Map.of(field, value))), """
            {"field":"%s","reason":"%s","message":"%s"}
            """.formatted(field, reason, message));
    }

    private void validation(ResponseEntity<String> response, String errors) {
        assertProblem(response, 400, """
            {"type":"https://docs.lalo.example/errors/validation-failed",
            "title":"Some of the data is not valid.","status":400,"code":"VALIDATION_FAILED",
            "detail":"Check the fields in the list.","instance":"/v1/me","errors":[%s]}
            """.formatted(errors));
    }

    private Instant updatedAt() {
        return jdbc.sql("select updated_at from org.user_profile where email=?")
                .param(email)
                .query(java.time.OffsetDateTime.class)
                .single()
                .toInstant();
    }

    private ResponseEntity<String> get(String jwt) {
        return client.get()
                .uri("/v1/me")
                .headers(h -> h.setBearerAuth(jwt))
                .retrieve()
                .toEntity(String.class);
    }

    private ResponseEntity<String> patch(String body) {
        return client.patch()
                .uri("/v1/me")
                .headers(h -> h.setBearerAuth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .toEntity(String.class);
    }

    private ObjectNode success(ResponseEntity<String> response) {
        assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(200);
        return (ObjectNode) JSON.readTree(response.getBody());
    }
}
