package smoke;

import static smoke.Http.*;

import java.util.Map;

record SmokeTokens(SmokeTarget target, Http http) {
    String login(String email, String password, boolean reject) {
        if (target.login != null) {
            try (var pages = new KeycloakPages(target, target.login)) {
                return pages.login(email, password, reject);
            }
        }
        var r = http.post(
                target.issuer + "/protocol/openid-connect/token",
                Map.of(
                        "client_id",
                        "comms-dev-cli",
                        "grant_type",
                        "password",
                        "username",
                        email,
                        "password",
                        password,
                        "scope",
                        "openid"));
        if (reject) {
            check("invalid_grant".equals(json(r, 400).path("error").asString("")), "Password refusal");
            return "";
        }
        return json(r, 200).get("access_token").asString();
    }
}
