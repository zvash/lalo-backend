package smoke;

import static smoke.Http.*;

import java.time.*;
import java.util.*;
import java.util.regex.*;
import tools.jackson.databind.JsonNode;

final class SmokeMailbox {
    private final String base;
    private final Http http;

    SmokeMailbox(SmokeTarget t, Http http) {
        this.base = t.mailbox + "/api/v1/";
        this.http = http;
    }

    Set<String> ids(String email) {
        var ids = new HashSet<String>();
        for (var msg : json(http.send(request(base + "search?query=" + encode("to:" + email))), 200)
                .get("messages")) {
            if (email.equals(msg.at("/To/0/Address").asString("")))
                ids.add(msg.get("ID").asString());
        }
        return ids;
    }

    String link(String email, Set<String> before, String subject, Pattern pattern) {
        long deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
        while (System.nanoTime() < deadline) {
            var fresh = ids(email);
            fresh.removeAll(before);
            if (!fresh.isEmpty()) {
                check(fresh.size() == 1, "Duplicate mail");
                String id = fresh.iterator().next();
                check(id.matches("[A-Za-z0-9_-]+"), "Mail ID");
                JsonNode msg = json(http.send(request(base + "message/" + id)), 200);
                check(
                        msg.path("To").size() == 1
                                && email.equals(msg.at("/To/0/Address").asString(""))
                                && subject.equals(msg.path("Subject").asString("")),
                        "Recipient or subject");
                var match = pattern.matcher(msg.path("Text").asString(""));
                check(match.find(), "Mail link");
                return match.group(1);
            }
            try {
                Thread.sleep(350);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Interrupted");
            }
        }
        throw new AssertionError("Mail timeout");
    }
}
