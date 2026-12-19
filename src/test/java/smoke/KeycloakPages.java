package smoke;

import static java.nio.charset.StandardCharsets.UTF_8;
import static smoke.Http.*;

import java.net.*;
import java.net.http.*;
import java.security.*;
import java.util.*;
import java.util.regex.*;
import smoke.SmokeTarget.CodeClient;

final class KeycloakPages implements AutoCloseable {
    private final SmokeTarget target;
    private final CodeClient client;
    private final Http browser;
    private final String state = random(24), verifier = random(32);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();

    static String random(int n) {
        byte[] data = new byte[n];
        RANDOM.nextBytes(data);
        return B64.encodeToString(data);
    }

    KeycloakPages(SmokeTarget t, CodeClient client) {
        this.target = t;
        this.client = client;
        browser = new Http(t, true);
    }

    public void close() {
        browser.close();
    }

    private String challenge() {
        try {
            return B64.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError("S256");
        }
    }

    private String oidc(String endpoint) {
        return target.issuer + "/protocol/openid-connect/" + endpoint;
    }

    private HttpResponse<String> start(String endpoint) {
        return follow(browser.send(request(oidc(endpoint) + "?"
                + form(Map.of(
                        "client_id",
                        client.name(),
                        "response_type",
                        "code",
                        "scope",
                        "openid",
                        "redirect_uri",
                        client.redirect(),
                        "state",
                        state,
                        "code_challenge",
                        challenge(),
                        "code_challenge_method",
                        "S256")))));
    }

    private HttpResponse<String> follow(HttpResponse<String> page) {
        for (int i = 0; i < 10; i++) {
            if (page.statusCode() / 100 != 3) return page;
            String next = page.headers().firstValue("location").orElseThrow();
            if (next.startsWith(client.redirect() + "?")) {
                code(next);
                return page;
            }
            page = browser.send(request(target.action(next)));
        }
        throw new AssertionError("Redirect limit");
    }

    String code(String next) {
        check(next.startsWith(client.redirect() + "?") && !next.contains("#"), "Callback");
        var query = new HashMap<String, String>();
        for (String pair : next.substring(client.redirect().length() + 1).split("&")) {
            var entry = pair.split("=", 2);
            check(
                    entry.length == 2
                            && query.put(URLDecoder.decode(entry[0], UTF_8), URLDecoder.decode(entry[1], UTF_8))
                                    == null,
                    "Callback fields");
        }
        check(
                state.equals(query.get("state"))
                        && !query.containsKey("error")
                        && !query.getOrDefault("code", "").isBlank(),
                "Callback state or code");
        return query.get("code");
    }

    private HttpResponse<String> submit(HttpResponse<String> page, String id, Map<String, String> values) {
        var tag = Pattern.compile("<form\\b[^>]*\\bid=\"" + id + "\"[^>]*>").matcher(page.body());
        check(page.statusCode() == 200 && tag.find(), "Missing " + id);
        var action = Pattern.compile("action=\"([^\"]+)\"").matcher(tag.group());
        check(action.find(), "Missing form action");
        return follow(browser.post(target.action(action.group(1)), values));
    }

    void register(String email, String password, String last) {
        var registration = start("registrations");
        var fields = new HashMap<>(Map.of("firstName", "Smoke", "lastName", last, "email", email));
        // Some themes collect the password only after the email challenge.
        if (registration.body().contains("name=\"password\"")) {
            fields.put("password", password);
            fields.put("password-confirm", password);
        }
        var page = submit(registration, "kc-register-form", fields);
        check(
                page.statusCode() == 200
                        && page.body().toLowerCase(Locale.ROOT).contains("verify your email")
                        && page.headers().firstValue("location").isEmpty(),
                "Verification challenge HTTP " + page.statusCode()
                        + (page.body().contains("kc-passwd-update-form") ? " update password" : ""));
    }

    private HttpResponse<String> open(String link) {
        check(link.startsWith(target.issuer + "/login-actions/action-token?"), "Action link");
        return follow(browser.send(request(target.action(link))));
    }

    void verify(String link, String password) {
        var page = open(link);
        if (page.body().contains("kc-passwd-update-form"))
            page = submit(
                    page, "kc-passwd-update-form", Map.of("password-new", password, "password-confirm", password));
        // Themes can finish on a confirmation page or redirect. SmokeChecks then signs in
        // afresh and requires /v1/me to accept the verified email for this exact account.
        check(
                page.statusCode() == 302
                        || page.statusCode() == 200 && !page.body().contains("kc-passwd-update-form"),
                "Verify address HTTP " + page.statusCode());
    }

    String login(String email, String password, boolean reject) {
        var page = submit(start("auth"), "kc-form-login", Map.of("username", email, "password", password));
        if (reject) {
            check(
                    (page.statusCode() == 200 || page.statusCode() == 401)
                            && page.body()
                                    .toLowerCase(Locale.ROOT)
                                    .matches("(?s).*invalid (username|email)( or email)? or password.*"),
                    "Old password refusal");
            return "";
        }
        check(page.statusCode() == 302, "Login redirect");
        String code = code(page.headers().firstValue("location").orElseThrow());
        return json(
                        browser.post(
                                oidc("token"),
                                Map.of(
                                        "grant_type",
                                        "authorization_code",
                                        "code",
                                        code,
                                        "code_verifier",
                                        verifier,
                                        "client_id",
                                        client.name(),
                                        "redirect_uri",
                                        client.redirect())),
                        200)
                .get("access_token")
                .asString();
    }

    void forgot(String email) {
        var page = start("auth");
        var href = Pattern.compile("href=\"([^\"]*/login-actions/reset-credentials[^\"]*)\"")
                .matcher(page.body());
        check(href.find(), "Forgot password");
        var form = follow(browser.send(request(target.action(href.group(1)))));
        check(submit(form, "kc-reset-password-form", Map.of("username", email)).statusCode() == 200, "Reset request");
    }

    void reset(String link, String password) {
        var page = submit(
                open(link), "kc-passwd-update-form", Map.of("password-new", password, "password-confirm", password));
        check(
                page.statusCode() == 200 && !page.body().contains("kc-passwd-update-form") || page.statusCode() == 302,
                "Set password");
    }

    void reuse(String link) {
        var page = open(link);
        check(page.statusCode() == 400 && !page.body().contains("kc-passwd-update-form"), "Reject reset reuse");
    }
}
