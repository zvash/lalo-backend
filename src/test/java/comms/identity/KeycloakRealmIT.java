package comms.identity;

import static fixture.keycloak.DevKeycloak.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class KeycloakRealmIT {
    private static final String PASSWORD = "Local-dev-pass-1";
    private final String email = UUID.randomUUID() + "@example.test";

    @BeforeAll
    static void start() {
        CONTAINER.start();
    }

    @Test
    void importsProductNameForBothRealms() throws Exception {
        assertThat(get("comms").path("displayName").asString()).isEqualTo("Zebra");
        assertThat(get("comms-ops").path("displayName").asString()).isEqualTo("Zebra operators");
    }

    @Test
    @DisplayName("ID-06: reject eleven characters and accept twelve")
    void length() throws Exception {
        String id = createUser(email, 201);
        assertThat(resetPassword(id, "abcdefghijk", 400))
                .containsIgnoringCase("minimum length")
                .contains("12");
        resetPassword(id, "abcdefghijkl", 204);
    }

    @Test
    @DisplayName("ID-06: reject the email as password")
    void address() throws Exception {
        assertThat(resetPassword(createUser(email, 201), email, 400)).containsIgnoringCase("email");
    }

    @Test
    @DisplayName("ID-06: ignore case on the deny list")
    void denyList() throws Exception {
        String id = createUser(email, 201);
        for (String password : List.of("password1234", "PASSWORD1234")) resetPassword(id, password, 400);
    }

    @Test
    @DisplayName("ID-07: five failures lock the account")
    void locked() throws Exception {
        failures(5);
        assertThat(passwordGrant(email, PASSWORD, 400).get("error").asString()).isEqualTo("invalid_grant");
    }

    @Test
    @DisplayName("ID-07: four failures still allow sign-in")
    void unlocked() throws Exception {
        failures(4);
        passwordGrant(email, PASSWORD, 200);
    }

    private void failures(int count) throws Exception {
        String id = createUser(email, 201);
        resetPassword(id, PASSWORD, 204);
        for (int i = 0; i < count; i++) {
            if (i > 0) Thread.sleep(1100);
            assertThat(passwordGrant(email, "wrong", 400).path("error").asString())
                    .isEqualTo("invalid_grant");
        }
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            var state = get("comms/attack-detection/brute-force/users/" + id);
            assertThat(state.get("numFailures").asInt()).isEqualTo(count);
            assertThat(state.get("disabled").asBoolean()).isEqualTo(count == 5);
        });
    }

    @Test
    @DisplayName("ID-07: temporary waits grow linearly after five failures in both realms")
    void policies() throws Exception {
        for (String realm : List.of("comms", "comms-ops")) {
            var r = get(realm);
            assertThat(r.get("passwordPolicy").asString())
                    .contains("length(12)", "notEmail", "notUsername", "passwordBlacklist(comms-denylist.txt)");
            assertThat(r.get("bruteForceProtected").asBoolean()).isTrue();
            assertThat(r.get("permanentLockout").asBoolean()).isFalse();
            assertThat(r.get("maxTemporaryLockouts").asInt()).isZero();
            assertThat(r.get("bruteForceStrategy").asString()).isEqualTo("LINEAR");
            assertThat(r.get("failureFactor").asInt()).isEqualTo(5);
            assertThat(r.get("waitIncrementSeconds").asInt()).isEqualTo(60);
            assertThat(r.get("maxFailureWaitSeconds").asInt()).isEqualTo(900);
            assertThat(r.get("maxDeltaTimeSeconds").asInt()).isEqualTo(43200);
            assertThat(r.get("quickLoginCheckMilliSeconds").asInt()).isEqualTo(1000);
            assertThat(r.get("minimumQuickLoginWaitSeconds").asInt()).isEqualTo(60);
        }
    }

    @Test
    @DisplayName("ID-01, ID-02, ID-05, USR-05: registration, verification, reset and unique email")
    void registration() throws Exception {
        var r = get("comms");
        for (String key : List.of(
                "registrationAllowed",
                "registrationEmailAsUsername",
                "loginWithEmailAllowed",
                "verifyEmail",
                "resetPasswordAllowed"))
            assertThat(r.get(key).asBoolean()).as(key).isTrue();
        assertThat(r.get("duplicateEmailsAllowed").asBoolean()).isFalse();
        assertThat(r.get("editUsernameAllowed").asBoolean()).isFalse();
        var attrs = r.get("attributes");
        for (String type : List.of("reset-credentials", "verify-email", "update-email"))
            assertThat(attrs.get("actionTokenGeneratedByUserLifespan." + type).asString())
                    .isEqualTo(type.equals("reset-credentials") ? "1800" : "86400");
        var action = get("comms/authentication/required-actions/UPDATE_EMAIL");
        assertThat(action.get("enabled").asBoolean()).isTrue();
        assertThat(action.at("/config/max_auth_age").asString()).isEqualTo("0");
        createUser(email, 201);
        createUser(email.toUpperCase(Locale.ROOT), 409);
    }

    @Test
    @DisplayName("ID-03, TRD 12.1: local access token claims")
    void claims() throws Exception {
        var parts = passwordGrant("mehmet@acme.test", PASSWORD, 200)
                .get("access_token")
                .asString()
                .split("\\.");
        var json = JsonMapper.builder().build();
        assertThat(json.readTree(Base64.getUrlDecoder().decode(parts[0]))
                        .get("alg")
                        .asString())
                .isEqualTo("RS256");
        var token = json.readTree(Base64.getUrlDecoder().decode(parts[1]));
        var aud = token.get("aud");
        assertThat(
                        aud.isArray()
                                ? aud.valueStream().anyMatch(a -> a.asString().equals("comms-api"))
                                : aud.asString().equals("comms-api"))
                .isTrue();
        assertThat(token.get("exp").asLong() - token.get("iat").asLong()).isEqualTo(300);
        assertThat(token.get("typ").asString()).isEqualTo("Bearer");
        assertThat(token.get("email_verified").asBoolean()).isTrue();
    }

    private String signIn() throws Exception {
        resetPassword(createUser(email, 201), PASSWORD, 204);
        return passwordGrant(email, PASSWORD, 200).get("refresh_token").asString();
    }

    private void rejected(String token) throws Exception {
        assertThat(refresh(token, 400).get("error").asString()).isEqualTo("invalid_grant");
    }

    @Test
    @DisplayName("TRD 12.1: replay also invalidates the replacement")
    void replay() throws Exception {
        String first = signIn();
        String second = refresh(first, 200).get("refresh_token").asString();
        assertThat(!first.equals(second)).isTrue();
        rejected(first);
        rejected(second);
    }

    @Test
    @DisplayName("ID-04: logout ends refresh access")
    void signOut() throws Exception {
        String token = signIn();
        logout(token);
        rejected(token);
    }

    @Test
    @DisplayName("ID-08: only the local CLI allows password grants")
    void clients() throws Exception {
        for (String realm : List.of("comms", "comms-ops")) {
            for (String name :
                    realm.equals("comms") ? List.of("comms-web", "comms-dev-cli") : List.of("comms-dev-cli")) {
                JsonNode c = get(realm + "/clients?clientId=" + name).get(0);
                boolean cli = name.equals("comms-dev-cli");
                assertThat(c.get("publicClient").asBoolean()).isTrue();
                assertThat(c.get("standardFlowEnabled").asBoolean()).isEqualTo(!cli);
                assertThat(c.get("implicitFlowEnabled").asBoolean()).isFalse();
                assertThat(c.get("directAccessGrantsEnabled").asBoolean()).isEqualTo(cli);
                assertThat(c.get("defaultClientScopes").toString())
                        .contains("\"profile\"", "\"email\"")
                        .doesNotContain("offline_access");
                assertThat(c.get("optionalClientScopes").toString()).doesNotContain("offline_access");
                if (!cli) {
                    assertThat(c.at("/attributes/pkce.code.challenge.method").asString())
                            .isEqualTo("S256");
                    assertThat(c.get("redirectUris")).hasSize(1);
                    assertThat(c.at("/redirectUris/0").asString())
                            .startsWith("http://127.0.0.1:")
                            .doesNotContain("*");
                }
                var mapper = c.get("protocolMappers")
                        .valueStream()
                        .filter(m -> m.path("protocolMapper").asString().equals("oidc-audience-mapper"))
                        .findFirst()
                        .orElseThrow()
                        .get("config");
                assertThat(mapper.get("included.custom.audience").asString())
                        .isEqualTo(realm.equals("comms") ? "comms-api" : "comms-ops-api");
                assertThat(mapper.get("access.token.claim").asString()).isEqualTo("true");
                assertThat(mapper.get("id.token.claim").asString()).isEqualTo("false");
            }
        }
    }

    @Test
    @DisplayName("Q1: client sessions inherit user and operator limits")
    void sessions() throws Exception {
        for (String realm : List.of("comms", "comms-ops")) {
            var r = get(realm);
            boolean ops = realm.equals("comms-ops");
            assertThat(passwordGrant(
                                    realm,
                                    ops ? "operator@app.test" : "mehmet@acme.test",
                                    PASSWORD,
                                    "openid offline_access",
                                    400)
                            .get("error")
                            .asString())
                    .isEqualTo("invalid_scope");
            if (ops) assertThat(r.get("registrationAllowed").asBoolean()).isFalse();
            assertThat(r.get("rememberMe").asBoolean()).isFalse();
            assertThat(r.get("clientSessionIdleTimeout").asInt()).isZero();
            assertThat(r.get("clientSessionMaxLifespan").asInt()).isZero();
            assertThat(r.get("offlineSessionMaxLifespanEnabled").asBoolean()).isTrue();
            assertThat(r.get("revokeRefreshToken").asBoolean()).isTrue();
            assertThat(r.get("refreshTokenMaxReuse").asInt()).isZero();
            for (String prefix : List.of("sso", "offline")) {
                assertThat(r.get(prefix + "SessionIdleTimeout").asInt()).isEqualTo(ops ? 900 : 604800);
                assertThat(r.get(prefix + "SessionMaxLifespan").asInt()).isEqualTo(ops ? 28800 : 2592000);
            }
        }
    }
}
