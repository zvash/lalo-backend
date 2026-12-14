package smoke;

import static smoke.Http.*;

import java.net.http.*;
import java.util.*;
import tools.jackson.databind.JsonNode;

record LaloApi(SmokeTarget target, Http http) {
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
        if (expected == 201)
            check(
                    res.headers()
                            .firstValue("location")
                            .orElse("")
                            .equals("/v1/orgs/" + node.get("id").asString()),
                    "Organization location");
        return node;
    }

    JsonNode get(String path, String token) {
        return call(path, token, null, 200);
    }
}
