package com.lalo.organizations;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static fixture.organizations.OrgRequests.*;
import static org.assertj.core.api.Assertions.*;

import com.lalo.identity.spi.*;
import com.lalo.shared.*;
import fixture.identity.*;
import fixture.organizations.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

@AccessWebTest
class OrganizationApiIT {
    @Autowired
    MembershipRows rows;

    @LocalServerPort
    int port;

    OrgRequests r;

    @BeforeEach
    void setup() {
        r = new OrgRequests(port);
    }

    @Test
    void createReplayAndRevoke() {
        String slug = slug();
        var key = UUID.randomUUID();
        var input = " " + slug.toUpperCase(Locale.ROOT) + " ";
        var first = r.create(input, key);
        var body = expect(first, 201);
        var id = new OrgId(UUID.fromString(body.get("id").asString()));
        var path = "/v1/orgs/" + id.value();
        assertThat(first.getHeaders().getLocation().getPath()).isEqualTo(path);
        assertThat(body.propertyNames())
                .containsExactlyInAnyOrder(
                        "id", "name", "description", "slug", "role", "createdAt", "username", "nickname");
        assertThat(body.get("name").asString()).isEqualTo("Acme");
        assertThat(body.get("description").isNull()).isTrue();
        assertThat(body.get("role").asString()).isEqualTo("OWNER");
        assertThat(body.get("slug").asString()).isEqualTo(slug);
        assertThat(expect(r.get(path), 200)).isEqualTo(body);
        var replay = r.create(input, key);
        assertThat(expect(replay, 201)).isEqualTo(body);
        assertThat(replay.getHeaders().getFirst("Idempotent-Replayed")).isEqualTo("true");
        fixture.web.ProblemAssertions.assertProblem(
                r.create(slug.toUpperCase(Locale.ROOT), UUID.randomUUID()), 409, """
{"type":"https://docs.lalo.example/errors/slug-taken","title":"This short name is already in use.","status":409,"code":"SLUG_TAKEN","instance":"/v1/orgs"}
""");
        assertThat(expect(r.get(path + "/audit-log"), 200).get("items")).hasSize(1);
        assertThat(r.get(path + "/audit-log").getBody()).contains("ORGANIZATION_CREATED");
        assertThat(expect(r.get("/v1/orgs"), 200).get("items")).hasSize(1);
        rows.put(id, r.user, OWNER, REMOVED);
        var denied = r.create(input, key);
        error(denied, 403, "NOT_A_MEMBER");
        assertThat(denied.getBody()).doesNotContain(slug);
    }

    @Test
    void replayBeforeRateLimit() {
        var key = UUID.randomUUID();
        var slug = slug();
        expect(r.create(slug, key), 201);
        for (int i = 1; i < 10; i++) expect(r.create(slug(), UUID.randomUUID()), 201);
        expect(r.create(slug, key), 201);
        var limited = r.create(slug(), UUID.randomUUID());
        error(limited, 429, "RATE_LIMITED");
        assertThat(limited.getHeaders().getFirst("Retry-After")).isNotBlank();
    }

    @Test
    void invalidFields() {
        invalid("name", " ", "NOT_BLANK");
        invalid("name", "😀".repeat(101), "SIZE");
        invalid("name", "a\u2028b", "PATTERN");
        invalid("slug", "ab", "SIZE");
        for (var value : List.of("a--b", "ab_c", "äbc", "Kbc")) invalid("slug", value, "PATTERN");
        invalid("description", "x".repeat(501), "SIZE");
    }

    void invalid(String field, String value, String reason) {
        var data = new HashMap<>(Map.of("name", "Acme", "slug", slug()));
        data.put(field, value);
        var message =
                switch (reason) {
                    case "NOT_BLANK" -> "Enter a value.";
                    case "SIZE" ->
                        switch (field) {
                            case "slug" -> "Use 3 to 40.";
                            case "name" -> "Use 100 characters or fewer.";
                            default -> "Use 500 characters or fewer.";
                        };
                    default -> "Use the correct format.";
                };
        fixture.web.ProblemAssertions.assertProblem(
                r.send("POST", "/v1/orgs", data, UUID.randomUUID()), 400, """
{"type":"https://docs.lalo.example/errors/validation-failed","title":"Some of the data is not valid.","status":400,"code":"VALIDATION_FAILED",
"detail":"Check the fields in the list.","instance":"/v1/orgs","errors":[{"field":"%s","reason":"%s","message":"%s"}]}
""".formatted(field, reason, message));
    }

    @Test
    void visibility() {
        error(r.get(r.path), 404, "ORGANIZATION_NOT_FOUND");
        for (var role : OrganizationRole.values()) {
            rows.put(r.org, r.user, role, ACTIVE);
            assertThat(expect(r.get(r.path), 200).get("role").asString()).isEqualTo(role.name());
        }
        for (var status : List.of(LEFT, REMOVED)) {
            rows.put(r.org, r.user, ADMIN, status);
            error(r.get(r.path), 403, "NOT_A_MEMBER");
        }
        rows.organizationStatus(r.org, "SUSPENDED");
        error(r.get(r.path), 404, "ORGANIZATION_NOT_FOUND");
    }

    @Test
    @org.junit.jupiter.api.DisplayName("ORG-01 ORG-17 requested creator name")
    void requested() {
        for (String invalid : List.of("ab", "a..b", "café")) {
            var response = r.send(
                    "POST", "/v1/orgs", Map.of("slug", slug(), "name", "Acme", "username", invalid), UUID.randomUUID());
            error(response, 400, "VALIDATION_FAILED");
            assertThat(response.getBody()).contains("username", invalid.equals("ab") ? "SIZE" : "PATTERN");
        }
        var key = UUID.randomUUID();
        var body = Map.of("slug", slug(), "name", "Acme", "username", " OLIVIA ");
        var first = expect(r.send("POST", "/v1/orgs", body, key), 201);
        String path = "/v1/orgs/" + first.get("id").asString();
        for (var node : List.of(first, expect(r.get(path), 200), expect(r.patch(path, Map.of()), 200))) {
            assertThat(node.get("username").asString()).isEqualTo("olivia");
            assertThat(node.get("nickname").isNull()).isTrue();
        }
        rows.jdbc()
                .sql("update org.membership set username='other' where org_id=?")
                .param(UUID.fromString(first.get("id").asString()))
                .update();
        assertThat(expect(r.send("POST", "/v1/orgs", body, key), 201)).isEqualTo(first);
    }
}
