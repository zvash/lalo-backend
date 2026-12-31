package fixture.isolation;

import static fixture.isolation.Actor.*;
import static fixture.isolation.NoData.*;

import fixture.isolation.IsolationCase.*;
import fixture.isolation.IsolationClient.Reply;
import fixture.realtime.ValkeyProbe;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.JsonNode;

public final class TenantIsolationEngine {
    public record Probe(String label, Supplier<List<String>> check) {
        public void run() {
            passed(check.get());
        }
    }

    final TenantWorld w;
    final NoData privacy;
    final ApiDocument doc;
    private final StringRedisTemplate redis;
    final List<Probe> probes = new ArrayList<>();
    final Map<String, String> before;

    public TenantIsolationEngine(TenantWorld world, ApiDocument document, StringRedisTemplate redis) {
        w = world;
        doc = document;
        this.redis = redis;
        privacy = new NoData(w.markers);
        before = w.state.snapshot("");
    }

    public List<Probe> probes(IsolationCatalog catalog) {
        passed(catalog.findings(doc));
        for (var entry : catalog.cases()) {
            var op = doc.get(entry.key());
            if (entry instanceof Tenant t) tenant(op, t);
            else {
                var check = entry instanceof Token t ? t.check() : ((OwnData) entry).check();
                switch (check) {
                    case PROFILE, MY_WORKSPACES, MY_ORGS -> {
                        for (var actor : List.of(GUS, MEHMET, SARA))
                            add(op, "USR-01 USR-04 " + actor, () -> {
                                var r = w.http.send(actor, "GET", op.path(), null);
                                var b = r.expect(200);
                                if (check == Check.MY_WORKSPACES)
                                    require(
                                            b.isArray()
                                                    && b.size() == 1
                                                    && w.b.equals(b.at("/0/workspaceId")
                                                            .asString("")),
                                            "own workspaces");
                                else if (check == Check.PROFILE)
                                    require(
                                            w.id(actor).equals(b.path("userId").asString(""))
                                                    && w.orgB.equals(b.at("/memberships/0/orgId")
                                                            .asString(""))
                                                    && b.path("memberships").size() == 1,
                                            "profile");
                                else
                                    require(
                                            w.orgB.equals(b.at("/items/0/id").asString(""))
                                                    && b.path("items").size() == 1
                                                    && b.path("nextCursor").isNull(),
                                            "own organizations");
                                return privacy.scan(r);
                            });
                    }
                    case TICKET -> {
                        for (var actor : List.of(GUS, MEHMET, SARA)) {
                            add(op, "CHT-05 " + actor, () -> ticket(op, actor));
                        }
                    }
                    case PATCH_PROFILE -> {} // Isolated write window in profileEdit.
                    case SLUG_CONFLICT ->
                        add(op, "ORG-01", () -> {
                            var body =
                                    ApiDocument.JSON.valueToTree(entry.body()).deepCopy();
                            ((tools.jackson.databind.node.ObjectNode) body).put("slug", "acme-" + w.run);
                            require(doc.valid(op, body), "slug sample");
                            return privacy.denied(w.http.send(GUS, "POST", op.path(), body), 409, "SLUG_TAKEN");
                        });
                    case PREVIEW -> {
                        for (var actor : new Actor[] {null, GUS}) add(op, "ORG-06 " + actor, () -> preview(actor));
                    }
                    case MISMATCH -> {
                        for (var actor : List.of(GUS, MEHMET, SARA))
                            add(op, "ORG-05 " + actor, () -> {
                                var r = w.http.send(actor, "POST", op.path().replace("{token}", w.pending), null);
                                tokenHeaders(r);
                                return privacy.denied(r, 403, "INVITATION_EMAIL_MISMATCH");
                            });
                    }
                }
            }
        }
        probes.add(new Probe("NFR-10 unchanged", () -> {
            w.state.drain();
            w.state.verify(before, "");
            return List.of();
        }));
        return List.copyOf(probes);
    }

    private List<String> ticket(Operation op, Actor actor) {
        var response = w.http.send(actor, op.method(), op.path(), null);
        var body = response.expect(200);
        require(Set.copyOf(body.propertyNames()).equals(Set.of("ticket", "expiresAt")), "ticket fields");
        require("no-store".equals(response.headers().getCacheControl()), "ticket cache control");
        var ticket = body.path("ticket").asString("");
        require(ticket.matches("[A-Za-z0-9_-]{43}"), "ticket format");
        require(w.id(actor).equals(redis.opsForValue().get(ValkeyProbe.ticketKey(ticket))), "ticket owner");
        try (var socket = new fixture.realtime.RealtimeClient(w.http.port, ticket)) {
            var ids = socket.ready();
            var expected = new java.util.HashSet<String>();
            for (var row : w.http.get(actor, "/v1/me/workspaces"))
                expected.add(row.get("workspaceId").asString());
            for (var id : ids) require(expected.remove(id.asString()), "unexpected socket membership");
            require(expected.isEmpty(), "missing socket membership");
        }
        return privacy.scan(response);
    }

    public void profileEdit(IsolationCatalog catalog) {
        var entry = catalog.cases().stream()
                .filter(c -> c instanceof OwnData o && o.check() == Check.PATCH_PROFILE)
                .findFirst()
                .orElseThrow();
        var snapshot = w.state.snapshot(w.id(GUS));
        var r = w.http.send(GUS, "PATCH", "/v1/me", entry.body());
        var profile = r.expect(200);
        require(
                profile.path("userId").asString().equals(w.id(GUS))
                        && profile.path("fullName")
                                .equals(ApiDocument.JSON
                                        .valueToTree(entry.body())
                                        .path("fullName"))
                        && profile.path("displayName").equals(profile.path("fullName"))
                        && profile.equals(w.http.get(GUS, "/v1/me")),
                "own edit");
        passed(privacy.scan(r));
        w.state.drain();
        w.state.verify(snapshot, w.id(GUS));
    }

    private List<String> preview(Actor actor) {
        String base = "/v1/invitations/";
        var success = w.http.send(actor, "GET", base + w.pending, null);
        tokenHeaders(success);
        var expected = Map.of(
                "organizationName", "Acme Design " + w.run, "inviterName", w.name(OLIVIA), "expiresAt", w.expires);
        require(success.expect(200).equals(ApiDocument.JSON.valueToTree(expected)), "preview fields");
        passed(privacy.scan(new Reply("", 200, success.headers(), ApiDocument.JSON.nullNode())));
        var old = w.http.send(actor, "GET", base + w.revoked, null);
        var missing = w.http.send(actor, "GET", base + "A".repeat(43), null);
        tokenHeaders(old);
        tokenHeaders(missing);
        return privacy.hidden(old, missing, "INVITATION_NOT_FOUND");
    }

    private void add(Operation op, String label, Supplier<List<String>> check) {
        probes.add(new Probe("NFR-10 " + label + " " + op.key(), () -> {
            var findings = check.get();
            if (!op.method().equals("GET")) w.state.verify(before, "");
            return findings;
        }));
    }

    private void tenant(Operation op, Tenant t) {
        var a = new HashMap<String, String>();
        var b = new HashMap<String, String>();
        t.resources().forEach((key, res) -> {
            a.put(key, w.resourcesA.get(res));
            b.put(key, w.resourcesB.get(res));
        });
        add(
                op,
                "P1 GUS",
                () -> privacy.hidden(
                        w.http.request(op, GUS, op.has("orgId") ? w.orgA : w.a, a, t.body(), t.query()),
                        w.http.request(op, GUS, UUID.randomUUID().toString(), a, t.body(), t.query()),
                        "ORGANIZATION_NOT_FOUND"));
        for (var actor : List.of(MEHMET, SARA))
            add(
                    op,
                    actor == MEHMET ? "P2 ORG-10 LEFT" : "P3 ID-11 REMOVED",
                    () -> privacy.denied(
                            w.http.request(op, actor, op.has("orgId") ? w.orgA : w.a, a, t.body(), t.query()),
                            403,
                            "NOT_A_MEMBER"));
        t.resources().forEach((key, res) -> {
            for (var actor : List.of(GUS, AHMED))
                add(op, (actor == GUS ? "P4 GUS " : "P5 AHMED ") + key, () -> {
                    if (res.status == 200) {
                        var real = w.http.request(
                                op,
                                actor,
                                op.has("orgId") ? w.orgB : w.b,
                                Map.of(key, a.get(key)),
                                t.body(),
                                t.query());
                        var missing = w.http.request(
                                op, actor, w.b, Map.of(key, UUID.randomUUID().toString()), t.body(), t.query());
                        var page = real.expect(200);
                        require(
                                page.equals(missing.expect(200))
                                        && real.headers()
                                                .headerNames()
                                                .equals(missing.headers().headerNames()),
                                "filter comparison");
                        require(
                                page.path("items").isArray()
                                        && page.path("items").isEmpty()
                                        && page.path("people").isEmpty()
                                        && page.path("nextCursor").isNull(),
                                "empty filter");
                        passed(privacy.scan(missing));
                        return privacy.scan(real);
                    }
                    var ids = new HashMap<>(b);
                    if (res == Resource.A_GROUP_MEMBER) ids.put("id", actor == GUS ? w.groupB : w.ahmedGroup);
                    if (key.equals("/userIds/0")) ids.put("id", w.groupB);
                    ids.put(key, a.get(key));
                    var r = w.http.request(op, actor, op.has("orgId") ? w.orgB : w.b, ids, t.body(), t.query());
                    ids.put(key, UUID.randomUUID().toString());
                    return privacy.hidden(
                            r,
                            w.http.request(op, actor, op.has("orgId") ? w.orgB : w.b, ids, t.body(), t.query()),
                            res.status,
                            res.code);
                });
        });
        if (!op.method().equals("GET") || !a.isEmpty() && !op.path().endsWith("/search/messages")) return;
        String path = op.path().replace("{orgId}", w.orgB).replace("{workspaceId}", w.b);
        add(op, "P6 GUS", () -> {
            if (path.endsWith("/search/messages")) {
                var result = w.http.send(GUS, "GET", path + "?q=Test", null);
                var hits = result.expect(200).path("items");
                require(!hits.isEmpty(), "B search results");
                for (var hit : hits)
                    require(
                            w.resourcesB
                                    .get(Resource.A_CONVERSATION)
                                    .equals(hit.path("conversationId").asString("")),
                            "B conversation");
                return privacy.scan(result);
            }
            if (path.endsWith("/search/members")) {
                var result = w.http.send(GUS, "GET", path + "?q=" + w.bPrefix, null);
                var hits = result.expect(200).path("items");
                require(!hits.isEmpty(), "B search hits");
                var active = Set.of(w.id(GUS), w.id(AHMED), w.id(MEHMET), w.id(SARA));
                for (var hit : hits) require(active.contains(hit.path("userId").asString("")), "B search member");
                return privacy.scan(result);
            }
            var r = w.http.send(GUS, "GET", path, null);
            if (r.status() != 200) return List.of("P6 HTTP " + r.status());
            if (op.has("cursor")) pages(path);
            else if (path.equals("/v1/orgs/" + w.orgB))
                require(w.orgB.equals(r.body().path("id").asString("")), "B detail");
            return privacy.scan(r);
        });
        if (op.has("cursor"))
            add(op, "P7 AHMED", () -> {
                String sample = path.endsWith("/search/members")
                        ? "&q=Nick"
                        : path.endsWith("/search/messages") ? "&q=Test" : "";
                String cursor = w.http.get(
                                AHMED,
                                op.path().replace("{orgId}", w.orgA).replace("{workspaceId}", w.a) + "?limit=1"
                                        + sample)
                        .path("nextCursor")
                        .asString("");
                require(!cursor.isBlank(), "A cursor");
                var r = w.http.send(AHMED, "GET", path + "?cursor=" + cursor + sample, null);
                if (path.contains("/search/") || path.endsWith("invitations") || path.endsWith("conversations")) {
                    require(
                            "cursor".equals(r.body().at("/errors/0/field").asString(""))
                                    && "INVALID_FORMAT"
                                            .equals(r.body()
                                                    .at("/errors/0/reason")
                                                    .asString("")),
                            "cursor validation");
                    return privacy.denied(r, 400, "VALIDATION_FAILED");
                }
                var rows = pages(path);
                var items = r.expect(200).path("items");
                require(items.isArray(), "cursor page");
                for (var item : items) require(rows.contains(item), "foreign cursor row");
                return privacy.scan(r);
            });
    }

    private List<JsonNode> pages(String path) {
        var rows = w.http.pages(GUS, path, r -> passed(privacy.scan(r)));
        require(!rows.isEmpty(), "B rows");
        boolean members = path.endsWith("members");
        String table = members
                ? "org.workspace_member"
                : path.endsWith("invitations") ? "org.invitation" : "iam.security_audit_log";
        String column = members ? "user_id" : "id";
        HashSet<String> ids;
        if (path.endsWith("conversations")) {
            ids = new HashSet<>(w.state
                    .db
                    .sql("""
select c.id::text from chat.conversation c join chat.conversation_member m on m.conversation_id=c.id and m.workspace_id=c.workspace_id
where c.workspace_id=?::uuid and m.user_id=?::uuid and c.status='ACTIVE' and m.status='ACTIVE'
""")
                    .params(w.b, w.id(GUS))
                    .query(String.class)
                    .list());
        } else {
            ids = new HashSet<>(w.state
                    .db
                    .sql("select " + column + "::text from " + table
                            + (members ? " where workspace_id=?::uuid" : " where org_id=?::uuid"))
                    .param(members ? w.b : w.orgB)
                    .query(String.class)
                    .list());
        }
        for (var item : rows) {
            String id = item.get(members ? "userId" : "id").asString();
            require(ids.remove(id), "B row");
            if (members) {
                String role = List.of(w.id(GUS), w.id(AHMED)).contains(id) ? "OWNER" : "MEMBER";
                require(
                        role.equals(item.at("/details/role").asString(""))
                                && "ACTIVE".equals(item.at("/details/status").asString("")),
                        "B membership");
            }
        }
        require(ids.isEmpty(), "missing B rows");
        return rows;
    }
}
