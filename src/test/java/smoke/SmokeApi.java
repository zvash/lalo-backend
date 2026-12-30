package smoke;

import static smoke.Http.*;

import java.net.http.*;
import java.util.*;
import tools.jackson.databind.JsonNode;

record SmokeApi(SmokeTarget target, Http http) {
    JsonNode call(String path, String bearer, Object body, int expected) {
        var req = request(target.api + "/v1/" + path);
        if (bearer != null) req.header("Authorization", "Bearer " + bearer);
        if (body != null)
            req.header("Content-Type", "application/json")
                    .header("Idempotency-Key", UUID.randomUUID().toString())
                    .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
        var res = http.send(req);
        var node = json(res, expected);
        if (expected == 401)
            check(
                    res.headers().firstValue("content-type").orElse("").startsWith("application/problem+json")
                            && "UNAUTHENTICATED".equals(node.path("code").asString("")),
                    "Start the backend first");
        if (expected == 201 && path.equals("orgs"))
            check(
                    res.headers()
                            .firstValue("location")
                            .orElse("")
                            .equals("/v1/orgs/" + node.get("id").asString()),
                    "Organization location");
        return node;
    }

    JsonNode write(String method, String path, String bearer, Object body, int status) {
        var request = request(target.api + "/v1/" + path)
                .header("Authorization", "Bearer " + bearer)
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
        var reply = http.send(request);
        if (status == 204) {
            check(reply.statusCode() == 204 && reply.body().isEmpty(), "Expected no content");
            return JSON.nullNode();
        }
        return json(reply, status);
    }

    JsonNode get(String path, String token) {
        return call(path, token, null, 200);
    }
}
