package com.lalo.identity;

import static fixture.web.ProblemAssertions.assertProblem;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class EmailNotVerifiedIT extends AccountHttpTestSupport {
    private static final String UNVERIFIED = """
                    {"type":"https://docs.lalo.example/errors/email-not-verified","title":"Verify your email address first.","status":403,"code":"EMAIL_NOT_VERIFIED"}
                    """;

    @Test
    void onlyBooleanTrueVerifiesAnEmail() {
        for (Object flag : new Object[] {false, null, "true", 1}) {
            assertProblem(
                    get(issuer.token(
                            c -> c.subject(subject).claim("email", email).claim("email_verified", flag))),
                    403,
                    UNVERIFIED);
        }
        assertThat(links(subject)).isZero();
        assertThat(profiles()).isZero();
        assertThat(gate.count(email)).isZero();
    }

    @Test
    void unverifiedBeforeMembership() {
        var token = issuer.token(c -> c.subject(subject).claim("email", email).claim("email_verified", false));
        assertProblem(
                fixture.web.ProbeConfiguration.client(port)
                        .get()
                        .uri("/v1/orgs/{orgId}/audit-log", java.util.UUID.randomUUID())
                        .headers(h -> h.setBearerAuth(token))
                        .retrieve()
                        .toEntity(String.class),
                403,
                UNVERIFIED);
        assertThat(links(subject)).isZero();
    }

    @Test
    void malformedEmailTakesPrecedence() {
        for (Object value : new Object[] {null, "", "  ", "malformed", "a@@b.com", 42}) {
            assertProblem(
                    get(issuer.token(
                            c -> c.subject(subject).claim("email", value).claim("email_verified", false))),
                    401,
                    """
                    {"type":"https://docs.lalo.example/errors/unauthenticated","title":"Sign in to continue.","status":401,"code":"UNAUTHENTICATED"}
                    """);
        }
        assertThat(links(subject)).isZero();
    }

    @Test
    void unverifiedChangeCannotTouchTheAccount() {
        var id = success(get(token()));
        jdbc.sql("update iam.identity_link set last_seen_at='epoch' where user_id=?")
                .param(id)
                .update();
        assertProblem(
                get(issuer.token(
                        c -> c.subject(subject).claim("email", "new-" + email).claim("email_verified", false))),
                403,
                UNVERIFIED);
        assertThat(jdbc.sql(
                                "select email from iam.identity_link where user_id=? and last_seen_at='epoch' and email_version=0")
                        .param(id)
                        .query(String.class)
                        .single())
                .isEqualTo(email);
        assertThat(profiles()).isOne();
        assertThat(gate.count("new-" + email)).isZero();
    }
}
