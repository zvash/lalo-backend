package comms;

import static fixture.isolation.IsolationCase.*;
import static fixture.isolation.Resource.*;

import fixture.isolation.IsolationCatalog;
import java.util.*;

/** TRD 12.4: one entry per public operation. Add the entry in the pull request that adds the operation. */
final class TenantIsolationCatalog {
    static final IsolationCatalog CASES = IsolationCatalog.of(
            tenant("GET /v1/workspaces/{workspaceId}/search/messages")
                    .query(Map.of("q", "Test"))
                    .resource("conversationId", A_CONVERSATION_FILTER)
                    .resource("with", A_USER_FILTER)
                    .resource("from", A_USER_FILTER),
            tenant("GET /v1/workspaces/{workspaceId}/search/members").query(Map.of("q", "a")),
            tenant("PATCH /v1/workspaces/{workspaceId}/conversations/{id}")
                    .resource("id", A_CONVERSATION)
                    .body(Map.of("name", "Rename")),
            tenant("DELETE /v1/workspaces/{workspaceId}/conversations/{id}/members/{userId}")
                    .resource("id", A_CONVERSATION)
                    .resource("userId", A_GROUP_MEMBER),
            tenant("POST /v1/workspaces/{workspaceId}/conversations/{id}/leave").resource("id", A_CONVERSATION),
            tenant("POST /v1/workspaces/{workspaceId}/conversations/{id}/members")
                    .resource("id", A_CONVERSATION)
                    .body(Map.of("userIds", List.of("0193a2c4-3333-7000-8000-0123456789ab")))
                    .bodyResource("/userIds/0", A_USER),
            tenant("POST /v1/workspaces/{workspaceId}/conversations/groups")
                    .body(Map.of("name", "Test", "memberIds", List.of("0193a2c4-3333-7000-8000-0123456789ab")))
                    .bodyResource("/memberIds/0", A_USER),
            tenant("GET /v1/workspaces/{workspaceId}/conversations/{id}/members")
                    .resource("id", A_CONVERSATION),
            tenant("PUT /v1/workspaces/{workspaceId}/conversations/{id}/read")
                    .resource("id", A_CONVERSATION)
                    .body(Map.of("lastReadSeq", 1)),
            tenant("PATCH /v1/workspaces/{workspaceId}/conversations/{id}/messages/{messageId}")
                    .resource("id", A_CONVERSATION)
                    .resource("messageId", A_MESSAGE)
                    .body(Map.of("text", "Intruder")),
            tenant("DELETE /v1/workspaces/{workspaceId}/conversations/{id}/messages/{messageId}")
                    .resource("id", A_CONVERSATION)
                    .resource("messageId", A_MESSAGE),
            tenant("GET /v1/workspaces/{workspaceId}/conversations"),
            tenant("POST /v1/workspaces/{workspaceId}/conversations/direct")
                    .body(Map.of("userId", "0193a2c4-3333-7000-8000-0123456789ab"))
                    .bodyResource("/userId", A_USER),
            tenant("GET /v1/workspaces/{workspaceId}/conversations/{id}").resource("id", A_CONVERSATION),
            tenant("GET /v1/workspaces/{workspaceId}/conversations/{id}/messages")
                    .resource("id", A_CONVERSATION),
            tenant("POST /v1/workspaces/{workspaceId}/conversations/{id}/messages")
                    .resource("id", A_CONVERSATION)
                    .body(Map.of("clientMessageId", "0193a2c4-9999-7000-8000-0123456789ab", "text", "Intruder")),
            // Organizations (milestone 8)
            tenant("GET /v1/orgs/{orgId}"),
            tenant("PATCH /v1/orgs/{orgId}").body(Map.of("name", "Intruder")),
            tenant("GET /v1/workspaces/{workspaceId}/members"),
            tenant("PATCH /v1/workspaces/{workspaceId}/members/me").body(Map.of("nickname", "Intruder")),
            tenant("PATCH /v1/workspaces/{workspaceId}/members/{userId}")
                    .body(Map.of("role", "ADMIN"))
                    .resource("userId", A_MEMBER),
            tenant("DELETE /v1/workspaces/{workspaceId}/members/{userId}").resource("userId", A_MEMBER),
            tenant("POST /v1/workspaces/{workspaceId}/leave"),
            // Invitations (milestone 9)
            tenant("GET /v1/orgs/{orgId}/invitations"),
            tenant("POST /v1/orgs/{orgId}/invitations")
                    .body(Map.of("emails", List.of("intruder@isolation.test"), "role", "MEMBER")),
            tenant("POST /v1/orgs/{orgId}/invitations/{id}/resend").resource("id", A_INVITATION),
            tenant("DELETE /v1/orgs/{orgId}/invitations/{id}").resource("id", A_INVITATION),
            // Identity (milestone 7)
            tenant("GET /v1/orgs/{orgId}/audit-log"),
            // No organization in the request (Q6)
            ownData("GET /v1/me/workspaces", "Own active workspaces", Check.MY_WORKSPACES),
            ownData("GET /v1/me", "USR-01: own profile and active memberships", Check.PROFILE),
            ownData("POST /v1/realtime/tickets", "CHT-05: a ticket opens only the caller's own events", Check.TICKET),
            ownData("PATCH /v1/me", "USR-02: changes only the caller", Check.PATCH_PROFILE)
                    .body(Map.of("fullName", "Changed Gus", "displayName", "Ignored")),
            ownData("GET /v1/orgs", "USR-04: own active organizations", Check.MY_ORGS),
            ownData("POST /v1/orgs", "ORG-01: a taken slug never names its holder", Check.SLUG_CONFLICT)
                    .body(Map.of("name", "Other", "slug", "acme-sample")),
            token("GET /v1/invitations/{token}", "ORG-06: the token holder sees three fields", Check.PREVIEW),
            token(
                    "POST /v1/invitations/{token}/accept",
                    "ORG-05: another verified address cannot use it",
                    Check.MISMATCH));
}
