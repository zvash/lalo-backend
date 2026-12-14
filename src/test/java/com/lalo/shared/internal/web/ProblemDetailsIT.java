package com.lalo.shared.internal.web;

import static fixture.web.ProblemAssertions.assertProblem;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;

import fixture.web.ProbeConfiguration;
import fixture.web.ProbeWebTest;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

@ProbeWebTest
class ProblemDetailsIT {
    private static final String GROUPS = "/v1/probe/groups";
    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final String TRACE_PARENT = TRACE_ID + "-00f067aa0ba902b7-01";
    private static final String UNAUTHENTICATED = """
            {"type":"https://docs.lalo.example/errors/unauthenticated","status":401,
             "title":"Sign in to continue.","code":"UNAUTHENTICATED"}
            """;
    private static final String NOT_FOUND = """
            {"type":"https://docs.lalo.example/errors/not-found","status":404,
             "title":"We could not find this.","code":"NOT_FOUND"}
            """;

    @LocalServerPort
    int port;

    RestClient client;

    @BeforeEach
    void setUp() {
        client = ProbeConfiguration.client(port)
                .mutate()
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer test-user")
                .build();
    }

    private ResponseEntity<String> createGroup(String body) {
        return client.post()
                .uri(GROUPS)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .accept(APPLICATION_JSON)
                .contentType(APPLICATION_JSON)
                .body(body)
                .retrieve()
                .toEntity(String.class);
    }

    @Test
    void validationListsFieldsInOrderEvenWhenClientAcceptsJson() {
        assertProblem(createGroup("""
                {"name":"","memberIds":[]}
                """), 400, """
                {"type":"https://docs.lalo.example/errors/validation-failed",
                 "title":"Some of the data is not valid.","status":400,"code":"VALIDATION_FAILED",
                 "detail":"Check the fields in the list.","instance":"/v1/probe/groups",
                 "errors":[
                   {"field":"memberIds","reason":"SIZE","message":"Use 1 to 99."},
                   {"field":"name","reason":"NOT_BLANK","message":"Enter a value."}
                 ]}
                """);
    }

    @Test
    void missingResourceIncludesItsPathAndTheCurrentTraceButNoQuery() {
        var path = "/v1/probe/conversations/" + UUID.randomUUID();
        var response = client.get()
                .uri(path + "?private=secret")
                .header("traceparent", "00-" + TRACE_PARENT)
                .retrieve()
                .toEntity(String.class);
        var trace = assertProblem(response, 404, """
                {"type":"https://docs.lalo.example/errors/conversation-not-found",
                 "title":"We could not find this conversation.","status":404,"code":"CONVERSATION_NOT_FOUND",
                 "instance":"%s"}
                """.formatted(path));
        assertThat(trace).isEqualTo(TRACE_ID);
    }

    @Test
    void extensionMembersAppearAtTheTopLevel() {
        var id = UUID.randomUUID();
        var response = client.post()
                .uri("/v1/probe/members")
                .contentType(APPLICATION_JSON)
                .body(List.of(id))
                .retrieve()
                .toEntity(String.class);
        assertProblem(response, 422, """
                {"type":"https://docs.lalo.example/errors/not-active-members","status":422,
                 "title":"Some people are not active members of this organization.","code":"NOT_ACTIVE_MEMBERS",
                 "instance":"/v1/probe/members","userIds":["%s"]}
                """.formatted(id));
    }

    @Test
    void malformedJsonOmitsFieldAdvice() {
        assertProblem(createGroup("{"), 400, """
                {"type":"https://docs.lalo.example/errors/validation-failed","status":400,
                 "title":"Some of the data is not valid.","code":"VALIDATION_FAILED","instance":"/v1/probe/groups"}
                """);
    }

    @Test
    void conversionErrorNamesTheArrayIndexWithoutTheValue() {
        assertProblem(createGroup("""
                {"name":"Group","memberIds":["secret"]}
                """), 400, """
                {"type":"https://docs.lalo.example/errors/validation-failed","status":400,
                 "title":"Some of the data is not valid.","code":"VALIDATION_FAILED","instance":"/v1/probe/groups",
                 "detail":"Check the fields in the list.",
                 "errors":[{"field":"memberIds[0]","reason":"INVALID_FORMAT","message":"Use the correct format."}]}
                """);
    }

    @Test
    void validationUsesPublicParameterAndHeaderNames() {
        var response = client.get()
                .uri("/v1/probe/parameters?limit=0")
                .header("X-Page", "0")
                .retrieve()
                .toEntity(String.class);
        assertProblem(response, 400, """
                {"type":"https://docs.lalo.example/errors/validation-failed","status":400,
                 "title":"Some of the data is not valid.","code":"VALIDATION_FAILED","instance":"/v1/probe/parameters",
                 "detail":"Check the fields in the list.",
                 "errors":[{"field":"X-Page","reason":"MIN","message":"Use 1 or more."},
                           {"field":"limit","reason":"MIN","message":"Use 1 or more."}]}
                """);
    }

    @Test
    void missingHeaderUsesCanonicalName() {
        var response =
                client.get().uri("/v1/probe/parameters?limit=1").retrieve().toEntity(String.class);
        assertProblem(response, 400, """
                {"type":"https://docs.lalo.example/errors/validation-failed","status":400,
                 "title":"Some of the data is not valid.","code":"VALIDATION_FAILED","instance":"/v1/probe/parameters",
                 "detail":"Check the fields in the list.",
                 "errors":[{"field":"X-Page","reason":"NOT_NULL","message":"Enter a value."}]}
                """);
    }

    @Test
    void parameterTypeMismatchDoesNotExposeTheValue() {
        var response = client.get()
                .uri("/v1/probe/parameters?limit=private")
                .header("X-Page", "1")
                .retrieve()
                .toEntity(String.class);
        assertProblem(response, 400, """
                {"type":"https://docs.lalo.example/errors/validation-failed","status":400,
                 "title":"Some of the data is not valid.","code":"VALIDATION_FAILED","instance":"/v1/probe/parameters",
                 "detail":"Check the fields in the list.",
                 "errors":[{"field":"limit","reason":"INVALID_FORMAT","message":"Use the correct format."}]}
                """);
    }

    @Test
    void omitsUnmappedAndSecretBearingPaths() {
        assertProblem(client.get().uri("/v1/unknown/secret").retrieve().toEntity(String.class), 404, NOT_FOUND);
        assertProblem(
                client.get()
                        .uri("/v1/probe/invitations/secret?private=value")
                        .retrieve()
                        .toEntity(String.class),
                404,
                NOT_FOUND);
        assertProblem(
                client.post()
                        .uri("/v1/probe/invitations/secret/accept")
                        .retrieve()
                        .toEntity(String.class),
                404,
                NOT_FOUND);
    }

    @Test
    void methodNotAllowedPreservesAllow() {
        var response = client.delete().uri(GROUPS).retrieve().toEntity(String.class);
        assertThat(response.getHeaders().getAllow()).contains(HttpMethod.POST);
        assertProblem(response, 405, """
                {"type":"https://docs.lalo.example/errors/method-not-allowed","status":405,
                 "title":"You cannot use this method here.","code":"METHOD_NOT_ALLOWED"}
                """);
    }

    @Test
    void unacceptableResponseFormatStillGetsProblemJson() {
        var response = client.get()
                .uri("/v1/probe/conversations/" + UUID.randomUUID())
                .accept(MediaType.TEXT_PLAIN)
                .retrieve()
                .toEntity(String.class);
        assertProblem(response, 406, """
                {"type":"https://docs.lalo.example/errors/not-acceptable","status":406,
                 "title":"We cannot send the response in this format.","code":"NOT_ACCEPTABLE"}
                """);
    }

    @Test
    void unsupportedContentType() {
        var response = client.post()
                .uri(GROUPS)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.TEXT_PLAIN)
                .body("private")
                .retrieve()
                .toEntity(String.class);
        assertProblem(response, 415, """
                {"type":"https://docs.lalo.example/errors/unsupported-media-type","status":415,
                 "title":"Use JSON for the request body.","code":"UNSUPPORTED_MEDIA_TYPE","instance":"/v1/probe/groups"}
                """);
    }

    @Test
    void internalFailureHidesExceptionDetails() {
        assertProblem(client.get().uri("/v1/probe/fail").retrieve().toEntity(String.class), 500, """
                {"type":"https://docs.lalo.example/errors/internal-error","status":500,
                 "title":"Something went wrong on our side.","code":"INTERNAL_ERROR","instance":"/v1/probe/fail"}
                """);
    }

    @Test
    void anonymousRequestGetsBearerChallengeAndCurrentTrace() {
        var response = ProbeConfiguration.client(port)
                .get()
                .uri("/v1/private/secret")
                .header("traceparent", "00-" + TRACE_PARENT)
                .retrieve()
                .toEntity(String.class);
        assertThat(response.getHeaders().getFirst(HttpHeaders.WWW_AUTHENTICATE)).isEqualTo("Bearer");
        assertThat(assertProblem(response, 401, UNAUTHENTICATED)).isEqualTo(TRACE_ID);
    }

    @Test
    void badTokenGetsSafeChallenge() {
        var response = client.get()
                .uri(GROUPS)
                .headers(headers -> headers.setBearerAuth("bad"))
                .retrieve()
                .toEntity(String.class);
        assertThat(response.getHeaders().getFirst(HttpHeaders.WWW_AUTHENTICATE))
                .isEqualTo("Bearer error=\"invalid_token\"");
        assertProblem(response, 401, UNAUTHENTICATED);
    }

    @Test
    void accessDenied() {
        assertProblem(client.get().uri("/v1/probe/forbidden").retrieve().toEntity(String.class), 403, """
                {"type":"https://docs.lalo.example/errors/forbidden","status":403,
                 "title":"You cannot do this.","code":"FORBIDDEN","instance":"/v1/probe/forbidden"}
                """);
    }

    @Test
    void retryAfterRoundsUpToWholeSeconds() {
        var response = client.get().uri("/v1/probe/retry").retrieve().toEntity(String.class);
        assertThat(response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("2");
        assertProblem(response, 429, """
                {"type":"https://docs.lalo.example/errors/rate-limited","status":429,
                 "title":"Too many requests. Wait and try again.","code":"RATE_LIMITED","instance":"/v1/probe/retry"}
                """);
    }

    @Test
    void firewallRejection() {
        var response = client.get()
                .uri(URI.create("http://127.0.0.1:" + port + "/v1//probe/secret"))
                .retrieve()
                .toEntity(String.class);
        assertProblem(response, 400, """
                {"type":"https://docs.lalo.example/errors/validation-failed","status":400,
                 "title":"Some of the data is not valid.","code":"VALIDATION_FAILED"}
                """);
    }

    @Test
    void preMvcFailuresOmitTheInstance() {
        assertProblem(client.get().uri("/v1/probe/filter").retrieve().toEntity(String.class), 413, """
                {"type":"https://docs.lalo.example/errors/payload-too-large","status":413,
                 "title":"The request is too large.","code":"PAYLOAD_TOO_LARGE"}
                """);
    }

    @Test
    void servletErrorDispatchKeepsTheOriginalTrace() {
        var response = client.get()
                .uri("/v1/probe/dispatch")
                .header("traceparent", "00-" + TRACE_PARENT)
                .retrieve()
                .toEntity(String.class);
        assertThat(assertProblem(response, 404, NOT_FOUND)).isEqualTo(TRACE_ID);
    }

    @Test
    void committedResponseIsLeftAlone() {
        var response = client.get().uri("/v1/probe/committed").retrieve().toEntity(String.class);
        assertThat(response.getBody()).isEqualTo("already sent");
    }
}
