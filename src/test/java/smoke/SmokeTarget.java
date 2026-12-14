package smoke;

import static smoke.Http.check;

import java.net.URI;
import java.util.*;

public final class SmokeTarget {
    record CodeClient(String name, String redirect) {}

    private record Approved(String api, String issuer, String mailbox, String domain, String callback) {}
    // P3 adds the reviewed tuple here. Runner arguments cannot extend it.
    private static final Set<Approved> STAGING = Set.of();
    final String api, issuer, mailbox, domain, environment;
    final CodeClient signup, login;

    public static SmokeTarget from(Map<String, String> values) {
        try {
            return new SmokeTarget(values);
        } catch (RuntimeException e) {
            throw new AssertionError("Invalid smoke settings");
        }
    }

    private SmokeTarget(Map<String, String> values) {
        environment = values.getOrDefault("SMOKE_TARGET", "local");
        check(Set.of("local", "staging").contains(environment), "SMOKE_TARGET");
        api = base(values.getOrDefault("SMOKE_API", "http://localhost:8080"), "", "SMOKE_API");
        issuer = base(
                values.getOrDefault("SMOKE_ISSUER", "http://localhost:8180/realms/lalo"),
                "/realms/lalo",
                "SMOKE_ISSUER");
        String mail = values.getOrDefault("SMOKE_MAILBOX", "mailpit:http://localhost:8025");
        check(mail.startsWith("mailpit:"), "SMOKE_MAILBOX");
        mailbox = base(mail.substring(8), "", "SMOKE_MAILBOX");
        domain = values.getOrDefault("SMOKE_DOMAIN", "smoke.lalo.test");
        check(domain.length() <= 180 && domain.matches("[a-z0-9]+(?:[.-][a-z0-9]+)+"), "SMOKE_DOMAIN");
        signup = client(values.getOrDefault("SMOKE_SIGNUP", "lalo-web:http://127.0.0.1:3000/callback"), "SMOKE_SIGNUP");
        String tokens = values.getOrDefault("SMOKE_TOKENS", "password:lalo-dev-cli");
        if (tokens.startsWith("pkce:")) login = client(tokens.substring(5), "SMOKE_TOKENS");
        else {
            check(local() && tokens.equals("password:lalo-dev-cli"), "SMOKE_TOKENS");
            login = null;
        }
        if (local()) check(domain.endsWith(".test"), "SMOKE_DOMAIN");
        else
            check(
                    signup.equals(login)
                            && STAGING.contains(new Approved(api, issuer, mailbox, domain, signup.redirect)),
                    "SMOKE_TARGET allowlist");
    }

    boolean local() {
        return environment.equals("local");
    }

    private CodeClient client(String value, String label) {
        String[] parts = value.split(":", 2);
        check(
                parts.length == 2
                        && (local()
                                ? Set.of("lalo-web", "lalo-mobile").contains(parts[0])
                                : parts[0].equals("lalo-smoke")),
                label);
        return new CodeClient(parts[0], base(parts[1], "/callback", label));
    }

    private String base(String raw, String path, String label) {
        URI uri;
        try {
            uri = URI.create(raw);
        } catch (Exception e) {
            throw new AssertionError(label);
        }
        check(
                uri.getHost() != null
                        && uri.getRawUserInfo() == null
                        && uri.getRawQuery() == null
                        && uri.getRawFragment() == null
                        && path.equals(uri.getRawPath())
                        && uri.getPort() != 0
                        && uri.getPort() <= 65535
                        && !uri.getRawAuthority().endsWith(":"),
                label);
        check("https".equals(uri.getScheme()) || local() && "http".equals(uri.getScheme()), label);
        if (local()) check(Set.of("localhost", "127.0.0.1", "[::1]").contains(uri.getHost()), label);
        return raw;
    }

    String action(String raw) {
        try {
            URI link = URI.create(issuer).resolve(raw.replace("&amp;", "&"));
            String prefix = issuer + "/login-actions/";
            check(
                    link.toString().startsWith(prefix)
                            && link.getRawFragment() == null
                            && link.getRawPath().matches("/realms/lalo/login-actions/[a-zA-Z0-9_-]+"),
                    "Unsafe Keycloak action");
            return link.toString();
        } catch (RuntimeException e) {
            throw new AssertionError("Unsafe Keycloak action");
        }
    }
}
