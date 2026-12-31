package fixture.isolation.conversation;

import static fixture.isolation.NoData.*;
import static fixture.isolation.conversation.ConversationCase.*;

import fixture.isolation.*;
import java.util.*;

public final class ConversationIsolationEngine {
    final ConversationWorld w;
    final ApiDocument doc;

    public ConversationIsolationEngine(ConversationWorld world, ApiDocument doc) {
        w = world;
        this.doc = doc;
    }

    public void unchanged(Runnable probes) {
        var baseline = w.digest();
        probes.run();
        require(baseline.equals(w.digest()), "C4 conversation state changed");
    }

    public List<String> byId(ById c) {
        var op = doc.get(c.key());
        var failures = new ArrayList<String>();
        for (var kind : c.kinds()) {
            String id = w.conversation(kind).toString();
            String key = op.has("conversationId") ? "conversationId" : "id";
            String org = w.org().toString();
            var ids = new HashMap<String, String>();
            ids.put(key, id);
            if (op.has("userId")) ids.put("userId", w.memberId());
            if (op.has("messageId")) ids.put("messageId", w.message(kind).toString());
            var absent = new HashMap<>(ids);
            absent.put(key, UUID.randomUUID().toString());
            if (kind != Kind.CLOSED_GROUP && op.method().equals("GET")) {
                var visible = w.http().request(op, w.participant(kind), org, ids, c.body());
                if (kind == Kind.DIRECT && op.path().endsWith("/conversations/{id}/members"))
                    require(
                            visible.status() == 409
                                    && "NOT_A_GROUP"
                                            .equals(visible.body().path("code").asString("")),
                            "DM member list");
                else require(visible.status() == 200, "authorized conversation");
            }
            var actors = new LinkedHashMap<String, Actor>();
            w.outsiders(kind).forEach((role, a) -> actors.put("C1 " + role, a));
            require(
                    actors.containsKey("C1 NEVER_JOINED")
                            && (kind != Kind.GROUP
                                    || w.outsiders(kind)
                                            .keySet()
                                            .containsAll(EnumSet.of(Outsider.LEFT_GROUP, Outsider.REMOVED_FROM_GROUP))),
                    "outsiders");
            if (kind == Kind.CLOSED_GROUP) actors.put("C2 participant", w.participant(kind));
            actors.forEach((role, actor) -> {
                var actual = w.http().request(op, actor, org, ids, c.body());
                var missing = w.http().request(op, actor, org, absent, c.body());
                var issues = new NoData(w.hiddenValues(kind)).hidden(actual, missing, "CONVERSATION_NOT_FOUND");
                if (!issues.isEmpty()) failures.add(role + " " + kind + " " + issues);
            });
        }
        return failures;
    }

    public void search(Search c) {
        var chat = (ChatConversationWorld) w;
        var path =
                doc.get(c.key()).path().replace("{workspaceId}", w.org().toString()) + "?q=\"" + chat.phrase() + "\"";
        for (var kind : List.of(Kind.DIRECT, Kind.GROUP)) {
            var id = w.conversation(kind).toString();
            org.awaitility.Awaitility.await()
                    .atMost(java.time.Duration.ofSeconds(5))
                    .pollInterval(java.time.Duration.ofMillis(500))
                    .until(() -> {
                        for (var hit : w.http().get(w.participant(kind), path).path("items"))
                            if (id.equals(hit.at(c.idPointer()).asString(""))) return true;
                        return false;
                    });
            var suffixes = new ArrayList<>(List.of("", "&conversationId=" + id));
            if (kind == Kind.DIRECT) suffixes.add("&with=" + chat.peer());
            for (var actor : w.outsiders(kind).values())
                for (var suffix : suffixes) {
                    var reply = w.http().send(actor, "GET", path + suffix, null);
                    var page = reply.expect(200);
                    require(page.path("items").isArray() && page.path("items").isEmpty(), "hidden search results");
                    passed(new NoData(w.hiddenValues(kind)).scan(reply));
                }
        }
    }

    public void listing(Listing c) {
        var op = doc.get(c.key());
        for (var kind : w.kinds())
            for (var actor : w.outsiders(kind).values()) {
                String id = w.conversation(kind).toString();
                var hidden = new HashMap<>(w.hiddenValues(kind));
                hidden.put(id, "conversation ID");
                String path = op.path().replace("{workspaceId}", w.org().toString());
                if (op.has("conversationId")) path += "?conversationId=" + id;
                var seen = new HashSet<String>();
                while (true) {
                    var r = w.http().send(actor, "GET", path, null);
                    var page = r.expect(200);
                    passed(new NoData(hidden).scan(r));
                    require(page.path("items").isArray(), "C3 listing");
                    for (var item : page.get("items"))
                        require(
                                item.at(c.idPointer()).isString()
                                        && !id.equals(item.at(c.idPointer()).asString()),
                                "C3 ID");
                    String cursor = page.path("nextCursor").asString(null);
                    if (cursor == null) break;
                    require(seen.add(cursor) && seen.size() < 100, "C3 paging");
                    path = path.split("[?&]cursor=")[0];
                    path += (path.contains("?") ? "&" : "?") + "cursor=" + cursor;
                }
            }
        for (var kind : w.kinds()) {
            if (kind == Kind.CLOSED_GROUP) continue;
            var id = w.conversation(kind).toString();
            var path = op.path().replace("{workspaceId}", w.org().toString());
            var items = w.http().get(w.participant(kind), path).get("items");
            require(
                    items.valueStream()
                            .anyMatch(item -> id.equals(item.at(c.idPointer()).asString(""))),
                    "C3 missing conversation");
        }
    }

    public void replay(ReplayScenario scenario) {
        var first = scenario.request().get();
        require(first.status() / 100 == 2, "initial success");
        scenario.revoke().run();
        unchanged(() -> {
            var retry = scenario.request().get();
            var markers = new HashMap<String, String>();
            for (var kind : w.kinds()) markers.putAll(w.hiddenValues(kind));
            passed(new NoData(markers)
                    .denied(
                            retry,
                            scenario.expectedCode().equals("NOT_A_MEMBER") ? 403 : 404,
                            scenario.expectedCode()));
        });
    }
}
