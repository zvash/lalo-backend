package smoke;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;
import tools.jackson.databind.*;
import tools.jackson.databind.json.JsonMapper;

final class Http implements AutoCloseable {
    static final JsonMapper JSON = new JsonMapper();
    static final Duration TIMEOUT = Duration.ofSeconds(10);
    private final HttpClient client;
    private final SmokeTarget target;
    private final Map<String, String> loopbackCookies;

    Http(SmokeTarget target, boolean browser) {
        this.target = target;
        var builder = HttpClient.newBuilder()
                .connectTimeout(TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .proxy(HttpClient.Builder.NO_PROXY);
        // Keycloak treats loopback as a secure context. The JDK omits its Secure cookies over local HTTP.
        loopbackCookies = browser && target.local() ? new LinkedHashMap<>() : null;
        if (browser && !target.local())
            builder.cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ORIGINAL_SERVER));
        client = builder.build();
    }

    public void close() {
        client.close();
    }

    static void check(boolean ok, String step) {
        if (!ok) throw new AssertionError(step);
    }

    static String encode(String v) {
        return URLEncoder.encode(v, UTF_8);
    }

    static String form(Map<String, String> values) {
        return values.entrySet().stream()
                .map(e -> e.getKey() + "=" + encode(e.getValue()))
                .collect(Collectors.joining("&"));
    }

    static HttpRequest.Builder request(String url) {
        return HttpRequest.newBuilder(URI.create(url)).timeout(TIMEOUT);
    }

    HttpResponse<String> send(HttpRequest.Builder builder) {
        try {
            if (loopbackCookies != null) {
                check(builder.build().uri().toString().startsWith(target.issuer + "/"), "Cookie origin");
                if (!loopbackCookies.isEmpty()) builder.header("Cookie", String.join("; ", loopbackCookies.values()));
            }
            var req = builder.build();
            if (!target.local() && req.uri().toString().startsWith(target.issuer + "/")) Thread.sleep(110);
            var result = client.send(req, HttpResponse.BodyHandlers.ofString());
            if (loopbackCookies != null)
                for (var header : result.headers().allValues("Set-Cookie")) {
                    String pair = header.split(";", 2)[0];
                    String name = pair.split("=", 2)[0];
                    if (pair.endsWith("=") || header.contains("Max-Age=0")) loopbackCookies.remove(name);
                    else loopbackCookies.put(name, pair);
                }
            return result;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted");
        } catch (Exception e) {
            throw new AssertionError("HTTP request failed");
        }
    }

    HttpResponse<String> post(String url, Map<String, String> data) {
        return send(request(url)
                .header(
                        "Origin",
                        URI.create(target.issuer).resolve("/").toString().replaceFirst("/$", ""))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form(data))));
    }

    static JsonNode json(HttpResponse<String> r, int status) {
        check(r.statusCode() == status, "Unexpected HTTP " + r.statusCode());
        try {
            return JSON.readTree(r.body());
        } catch (RuntimeException e) {
            throw new AssertionError("Invalid JSON");
        }
    }
}
