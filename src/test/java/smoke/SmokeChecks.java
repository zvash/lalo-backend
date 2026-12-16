package smoke;

import static smoke.Http.*;

import java.util.*;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;

public final class SmokeChecks implements AutoCloseable {
    private final SmokeTarget target;
    private final Http http;
    private final SmokeMailbox mail;
    private final SmokeTokens tokens;
    private final LaloApi api;
    private final Consumer<String> output;
    private final String run = UUID.randomUUID().toString().replace("-", "").substring(0, 24);
    private final String name = "Smoke " + run;
    private final Pattern action;
    private String step;

    private record Account(String email, String password, String token, JsonNode profile) {
        @Override
        public String toString() {
            return "Smoke account";
        }
    }

    public SmokeChecks(SmokeTarget target, Consumer<String> output) {
        this.target = target;
        this.output = output;
        http = new Http(target, false);
        mail = new SmokeMailbox(target, http);
        tokens = new SmokeTokens(target, http);
        api = new LaloApi(target, http);
        action = Pattern.compile("(" + Pattern.quote(target.issuer) + "/login-actions/action-token\\?[^\\s<>]+)");
    }

    public void close() {
        http.close();
    }

    public void run() {
        output.accept("Smoke checks against " + target.environment + ", run " + run);
        try {
            step = "F1.0 Start the backend first";
            api.call("me", null, null, 401);
            output.accept("PASS F1.0 401 UNAUTHENTICATED");
            var owner = signup("f1", "Owner");
            step = "F1.7";
            var org = api.call("orgs", owner.token, Map.of("name", name, "slug", "smoke-" + run), 201);
            String id = UUID.fromString(org.get("id").asString()).toString();
            check("OWNER".equals(org.path("role").asString("")), "Owner role");
            listed(owner, id, "OWNER");
            output.accept("PASS F1.7 ORG-01 Owner");
            invite(owner, id);
            reset(owner);
        } catch (RuntimeException e) {
            throw new AssertionError(step + " failed");
        } catch (AssertionError e) {
            throw new AssertionError(step + " " + e.getMessage());
        }
    }

    private void listed(Account account, String id, String role) {
        var org = api.get("orgs", account.token).at("/items/0");
        check(
                id.equals(org.path("id").asString(""))
                        && role.equals(org.path("role").asString("")),
                "Organization list");
    }

    private Account signup(String prefix, String role) {
        String email = prefix + "-" + run + "@" + target.domain, password = "Smoke-" + KeycloakPages.random(18);
        step = prefix.equals("f1") ? "F1.1–F1.4" : "F2.4";
        var before = mail.ids(email);
        try (var pages = new KeycloakPages(target, target.signup)) {
            pages.register(email, password, role + " " + run);
            if (target.login == null) tokens.login(email, password, true);
            pages.verify(mail.link(email, before, "Verify email", action), password);
        }
        output.accept("PASS " + step + " ID-01 ID-02 registered and verified");
        if (prefix.equals("f1")) step = "F1.5–F1.6";
        String token = tokens.login(email, password, false);
        var profile = api.get("me", token);
        String id = UUID.fromString(profile.get("userId").asString()).toString();
        check(
                email.equals(profile.path("email").asString(""))
                        && profile.path("memberships").isArray()
                        && profile.get("memberships").isEmpty()
                        && id.equals(api.get("me", token).path("userId").asString("")),
                "First profile");
        output.accept("PASS " + step + " ID-03 USR-01 stable profile");
        return new Account(email, password, token, profile);
    }

    private void invite(Account owner, String org) {
        String email = "f2-" + run + "@" + target.domain;
        step = "F2.1";
        var before = mail.ids(email);
        var invite = api.call(
                        "orgs/" + org + "/invitations",
                        owner.token,
                        Map.of("emails", List.of(email), "role", "MEMBER"),
                        200)
                .at("/items/0");
        check("INVITED".equals(invite.path("result").asString("")), "Invitation result");
        UUID.fromString(invite.get("invitationId").asString());
        java.time.Instant.parse(invite.get("expiresAt").asString());
        step = "F2.2";
        String path = "invitations/"
                + mail.link(
                        email, before, "Join " + name + " on Lalo", Pattern.compile("#([A-Za-z0-9_-]{43})(?=\\s|$)"));
        step = "F2.3";
        check(
                api.get(path, null)
                        .equals(JSON.valueToTree(Map.of(
                                "organizationName",
                                name,
                                "inviterName",
                                owner.profile.get("displayName"),
                                "expiresAt",
                                invite.get("expiresAt")))),
                "Preview");
        output.accept("PASS F2.1–F2.3 ORG-03 ORG-06 invitation and preview");
        var guest = signup("f2", "Member");
        step = "F2.5";
        var accepted = api.call(path + "/accept", guest.token, Map.of(), 200);
        check(
                "MEMBER".equals(accepted.path("role").asString(""))
                        && org.equals(accepted.path("id").asString("")),
                "Accepted membership");
        listed(guest, org, "MEMBER");
        check(
                api.get("orgs/" + org + "/members", owner.token)
                        .get("items")
                        .valueStream()
                        .anyMatch(row -> row.get("userId").equals(guest.profile.get("userId"))
                                && "ACTIVE".equals(row.at("/details/status").asString(""))
                                && "MEMBER".equals(row.at("/details/role").asString(""))),
                "Owner member list");
        output.accept("PASS F2.5 ORG-05 active membership");
        output.accept("SKIP F2.6 member search (milestone 17)");
        direct(owner, guest, org);
    }

    private RealtimeSocket open(Account user) {
        return new RealtimeSocket(
                target,
                api.write("POST", "realtime/tickets", user.token, Map.of(), 200)
                        .get("ticket")
                        .asString());
    }

    private void direct(Account owner, Account guest, String org) {
        step = "F3.1";
        output.accept("SKIP F3.1 member search (milestone 17)");
        String base = "orgs/" + org;
        var member = api.get(base + "/members?status=ACTIVE", owner.token)
                .get("items")
                .valueStream()
                .filter(row -> row.get("userId").equals(guest.profile.get("userId")))
                .findFirst()
                .orElseThrow();
        output.accept("PASS F3.1 member list");
        step = "F3.2";
        var list = base + "/conversations";
        var peer = Map.of("userId", member.get("userId"));
        var id = api.write("POST", list + "/direct", owner.token, peer, 201).get("id");
        check(
                id.equals(api.write("POST", list + "/direct", owner.token, peer, 200)
                        .get("id")),
                "DM identity");
        output.accept("PASS F3.2 CHT-01");
        step = "F3.WS";
        try (var receiver = open(guest);
                var echo = open(owner)) {
            for (var socket : List.of(receiver, echo)) socket.next("session.ready", System.nanoTime() + 5000000000L);
            receiver.rejectReuse();
            output.accept("PASS F3.WS tickets and connections");
            step = "F3.3–F3.5";
            String path = list + "/" + id.asString();
            long end = System.nanoTime() + 5000000000L;
            var posted = api.write(
                    "POST",
                    path + "/messages",
                    owner.token,
                    Map.of("clientMessageId", UUID.randomUUID(), "text", "Welcome to the team!"),
                    201);
            check(posted.get("seq").asLong() == 1, "First sequence");
            for (var socket : List.of(receiver, echo)) {
                var push = socket.next("message.created", end).get("message");
                check(push.get("id").equals(posted.get("id")) && push.get("seq").asLong() == 1, "Message identity");
            }
            output.accept("PASS F3.3–F3.5 CHT-05");
            step = "F3.6";
            var item = api.get(list, guest.token).at("/items/0");
            check(id.equals(item.get("id")) && item.get("unreadCount").asLong() == 1, "Unread");
            var read = api.write("PUT", path + "/read", guest.token, Map.of("lastReadSeq", item.get("lastSeq")), 200);
            check(read.get("unreadCount").asLong() == 0, "Read");
            var frame = receiver.next("conversation.read", System.nanoTime() + 5000000000L);
            check(
                    id.equals(frame.get("conversationId"))
                            && frame.get("lastReadSeq").asLong() == 1,
                    "Private read");
            long quiet = System.nanoTime() + 3000000000L;
            echo.quiet(quiet);
            receiver.quiet(quiet);
            output.accept("PASS F3.6 CHT-11");
        }
    }

    private void reset(Account owner) {
        step = "R.1";
        var before = mail.ids(owner.email);
        try (var pages = new KeycloakPages(target, target.signup)) {
            pages.forgot(owner.email);
        }
        String link = mail.link(owner.email, before, "Reset password", action);
        String password = "Smoke-" + KeycloakPages.random(18);
        step = "R.2";
        try (var pages = new KeycloakPages(target, target.signup)) {
            pages.reset(link, password);
        }
        step = "R.3";
        try (var pages = new KeycloakPages(target, target.signup)) {
            pages.reuse(link);
        }
        step = "R.4";
        tokens.login(owner.email, owner.password, true);
        check(!tokens.login(owner.email, password, false).isBlank(), "New password");
        output.accept("PASS R.1–R.4 ID-05 single-use reset, old password refused and new password accepted");
    }
}
