package comms.shared.internal.web;

import static fixture.web.ProbeConversations.CLOSED_CONVERSATION;
import static fixture.web.ProbeConversations.ORG;
import static fixture.web.ProbeConversations.OTHER_ORG;
import static fixture.web.ProbeConversations.X_CONVERSATION;
import static fixture.web.ProbeConversations.Y_CONVERSATION;
import static fixture.web.ProblemAssertions.assertProblem;
import static org.assertj.core.api.Assertions.assertThat;

import fixture.web.ProbeConfiguration;
import fixture.web.ProbeWebTest;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

@ProbeWebTest
class NotFoundInsteadOfForbiddenIT {
    private final RestClient client;

    NotFoundInsteadOfForbiddenIT(@LocalServerPort int port) {
        client = ProbeConfiguration.client(port);
    }

    @Test
    @DisplayName("NFR-10: only current participants can distinguish a conversation from a missing one")
    void hidesOtherConversations() {
        assertVisible("x", X_CONVERSATION);
        assertVisible("y", Y_CONVERSATION);
        assertHidden("x", ORG, Y_CONVERSATION);
        assertHidden("x", ORG, CLOSED_CONVERSATION);
        assertHidden("x", OTHER_ORG, X_CONVERSATION);
    }

    @ParameterizedTest
    @ValueSource(strings = {"removed-group", "left-group"})
    @DisplayName("GRP-08, GRP-09: former group members still in the organization get the same 404")
    void hidesGroupAfterMembershipEnds(String user) {
        assertHidden(user, ORG, Y_CONVERSATION);
    }

    @ParameterizedTest
    @ValueSource(strings = {"removed-org", "left-org"})
    @DisplayName("ID-11: former organization members get 403 regardless of conversation access")
    void rejectsFormerOrganizationMembersBeforeConversationLookup(String user) {
        for (var id : List.of(X_CONVERSATION, UUID.randomUUID())) {
            var path = path(ORG, id);
            assertProblem(get(user, path), 403, """
                    {"type":"https://docs.app.example/errors/not-a-member","status":403,
                     "title":"You are no longer a member of this organization.","code":"NOT_A_MEMBER",
                     "instance":"%s"}
                    """.formatted(path));
        }
    }

    @Test
    void hidesUnknownOrganizationsAndOnesTheCallerNeverJoined() {
        for (var orgId : List.of(OTHER_ORG, UUID.randomUUID())) {
            var path = path(orgId, Y_CONVERSATION);
            assertProblem(get("y", path), 404, """
                    {"type":"https://docs.app.example/errors/organization-not-found","status":404,
                     "title":"We could not find this organization.","code":"ORGANIZATION_NOT_FOUND",
                     "instance":"%s"}
                    """.formatted(path));
        }
    }

    private void assertVisible(String user, UUID id) {
        var response = get(user, path(ORG, id));
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).isEqualTo("{\"id\":\"" + id + "\"}");
    }

    private void assertHidden(String user, UUID orgId, UUID id) {
        var hidden = assertConversationNotFound(user, path(orgId, id));
        var missing = assertConversationNotFound(user, path(orgId, UUID.randomUUID()));
        assertThat(hidden.getHeaders().headerNames())
                .isEqualTo(missing.getHeaders().headerNames());
    }

    private ResponseEntity<String> assertConversationNotFound(String user, String path) {
        var response = get(user, path);
        assertProblem(response, 404, """
                {"type":"https://docs.app.example/errors/conversation-not-found",
                 "title":"We could not find this conversation.","status":404,"code":"CONVERSATION_NOT_FOUND",
                 "instance":"%s"}
                """.formatted(path));
        return response;
    }

    private ResponseEntity<String> get(String user, String path) {
        return client.get()
                .uri(path)
                .headers(headers -> headers.setBearerAuth("test-" + user))
                .retrieve()
                .toEntity(String.class);
    }

    private static String path(UUID workspaceId, UUID id) {
        return "/v1/probe/workspaces/" + workspaceId + "/conversations/" + id;
    }
}
