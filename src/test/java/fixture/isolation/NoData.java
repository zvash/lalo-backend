package fixture.isolation;

import fixture.isolation.IsolationClient.Reply;
import java.util.*;
import org.springframework.http.MediaType;
import tools.jackson.databind.node.ObjectNode;

public final class NoData {
    private final Map<String, String> markers;

    public NoData(Map<String, String> markers) {
        this.markers = markers;
    }

    public List<String> scan(Reply r) {
        return scan(r, r.body());
    }

    private List<String> scan(Reply r, Object body) {
        var leaks = new ArrayList<String>();
        String text = (body + " " + r.headers()).toLowerCase(Locale.ROOT);
        markers.forEach((value, label) -> {
            if (text.contains(value.toLowerCase(Locale.ROOT))) leaks.add("N5 " + label);
        });
        return leaks;
    }

    public static void require(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    public static void tokenHeaders(Reply r) {
        require(
                Arrays.stream(Objects.toString(r.headers().getCacheControl(), "")
                                        .split(","))
                                .map(String::trim)
                                .anyMatch("no-store"::equalsIgnoreCase)
                        && !r.body().has("instance"),
                "token privacy");
    }

    private static ObjectNode normalized(Reply r) {
        var copy = r.body() instanceof ObjectNode object ? object.deepCopy() : ApiDocument.JSON.createObjectNode();
        copy.remove("traceId");
        copy.remove("instance");
        return copy;
    }

    public List<String> denied(Reply r, int status, String code) {
        var issues = new ArrayList<String>();
        var b = r.body();
        var h = r.headers();
        if (r.status() != status || !code.equals(b.path("code").asString(""))) issues.add("N1 HTTP " + r.status());
        if (!MediaType.APPLICATION_PROBLEM_JSON.isCompatibleWith(h.getContentType())) issues.add("N2 content type");
        var fields = new HashSet<>(List.of("type", "title", "detail", "status", "code", "traceId", "instance"));
        if (status == 422
                && code.equals("NOT_ACTIVE_MEMBERS")
                && (r.path().endsWith("/groups") || r.path().endsWith("/members"))) {
            fields.add("errors");
            var expected = List.of(Map.of(
                    "field",
                    r.path().endsWith("/groups") ? "memberIds[0]" : "userIds[0]",
                    "reason",
                    code,
                    "message",
                    "Some people are not active members of this organization."));
            if (!b.path("errors").equals(ApiDocument.JSON.valueToTree(expected))) issues.add("N3 indexed errors");
        }
        if (status == 400) fields.add("errors");
        if (!fields.containsAll(b.propertyNames())
                || !b.path("status").isIntegralNumber()
                || b.path("status").asInt() != status
                || !b.path("type")
                        .asString("")
                        .endsWith("/" + code.toLowerCase(Locale.ROOT).replace('_', '-'))
                || b.path("title").asString("").isBlank()
                || b.has("detail") && !b.get("detail").isString()) issues.add("N3 problem fields");
        for (String header : List.of("Location", "Idempotent-Replayed", "Set-Cookie"))
            if (h.containsHeader(header)) issues.add("N4 " + header);
        if (!b.path("traceId").asString("").matches("[a-fA-F0-9]{32}")
                || b.has("instance") && !r.path().equals(b.get("instance").asString("")))
            issues.add("N5 trace or path");
        issues.addAll(scan(r, normalized(r)));
        return issues;
    }

    public List<String> hidden(Reply actual, Reply reference, String code) {
        return hidden(actual, reference, 404, code);
    }

    public List<String> hidden(Reply actual, Reply reference, int status, String code) {
        var issues = denied(actual, status, code);
        for (String s : denied(reference, status, code)) issues.add("reference " + s);
        if (actual.status() != reference.status()
                || !actual.headers().headerNames().equals(reference.headers().headerNames())
                || !normalized(actual).equals(normalized(reference))) issues.add("N6 mismatch");
        return issues;
    }

    public static void passed(List<String> issues) {
        require(issues.isEmpty(), issues.toString());
    }
}
