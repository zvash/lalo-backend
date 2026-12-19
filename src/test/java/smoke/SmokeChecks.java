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
            var org = api.call(
                    "orgs", owner.token, Map.of("name", name, "slug", "smoke-" + run, "username", "owner-" + run), 201);
            String id = UUID.fromString(org.get("id").asString()).toString();
            check("OWNER".equals(org.path("role").asString("")), "Owner role");
            listed(owner, id, "OWNER");
            output.accept("PASS F1.7 ORG-01 Owner");
            check(("owner-" + run).equals(org.path("username").asString("")), "Creator username");
            output.accept("PASS F1.7 ORG-01 ORG-17 requested username");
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
        step = switch (prefix) {
            case "f1" -> "F1.1–F1.4";
            case "f2" -> "F2.4";
            default -> "F4 setup " + role;
        };
        var before = mail.ids(email);
        try (var pages = new KeycloakPages(target, target.signup)) {
            pages.register(email, password, role + " " + run);
            if (target.login == null) {
                tokens.login(email, password, true);
                // Let Keycloak finish recording the deliberate rejection before the verification
                // action updates the password. The local realm checks rapid logins over one second.
                try {
                    Thread.sleep(1100);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Registration interrupted", interrupted);
                }
            }
            pages.verify(mail.link(email, before, "Verify email", action), password);
        }
        var registration = step;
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
        output.accept("PASS " + registration + " ID-01 ID-02 registered and verified");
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
        var accepted = api.call(path + "/accept", guest.token, Map.of("username", "guest-" + run), 200);
        check(("guest-" + run).equals(accepted.path("username").asString("")), "Guest username");
        output.accept("PASS F2.5 ORG-05 ORG-17 requested username");
        String nickname = "احمد‏";
        check(
                nickname.equals(api.write(
                                "PATCH", "orgs/" + org + "/members/me", guest.token, Map.of("nickname", nickname), 200)
                        .path("nickname")
                        .asString("")),
                "Nickname");
        output.accept("PASS ORG-18 nickname round trip");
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
        var member = join(owner, org, "n1", "MEMBER");
        var admin = join(owner, org, "n2", "ADMIN");
        groups(org, guest, member, owner, admin);
    }

    private Account join(Account owner, String org, String prefix, String role) {
        var account = signup(prefix, role);
        var before = mail.ids(account.email);
        api.call(
                "orgs/" + org + "/invitations",
                owner.token,
                Map.of("emails", List.of(account.email), "role", role),
                200);
        var link = mail.link(
                account.email, before, "Join " + name + " on Lalo", Pattern.compile("#([A-Za-z0-9_-]{43})(?=\\s|$)"));
        var joined = api.call("invitations/" + link + "/accept", account.token, Map.of(), 200);
        String generated = joined.path("username").asString("");
        check(!generated.isBlank() && !generated.contains("@") && !generated.contains(run), "Generated username");
        listed(account, org, role);
        return account;
    }

    private long deadline() {
        return System.nanoTime() + 10_000_000_000L;
    }

    private void system(RealtimeSocket socket, String type) {
        check(
                type.equals(socket.next("message.created", deadline())
                        .at("/message/system/type")
                        .asString("")),
                "System message");
    }

    private void handover(RealtimeSocket socket, String type, Account next) {
        system(socket, type);
        system(socket, "creatorChanged");
        check(
                next.profile
                        .get("userId")
                        .equals(socket.next("conversation.updated", deadline()).get("creatorId")),
                "New creator");
    }

    private void groups(String org, Account creator, Account member, Account owner, Account admin) {
        step = "F4.1–F4.3";
        String base = "orgs/" + org, list = base + "/conversations";
        var first = owner.profile.get("userId");
        var second = member.profile.get("userId");
        try (var s = open(creator);
                var echo = open(creator);
                var m = open(member);
                var i = open(owner);
                var a = open(admin)) {
            for (var device : List.of(s, echo, m, i, a)) device.next("session.ready", deadline());
            var initial = List.of(s, echo, m, i);
            var group = api.call(
                            list + "/groups",
                            creator.token,
                            Map.of("name", "Release team", "memberIds", List.of(first, second)),
                            201)
                    .get("id");
            var url = list + "/" + group.asString();
            for (var device : initial) {
                check(
                        group.equals(
                                device.next("conversation.created", deadline()).get("conversationId")),
                        "Created group");
                system(device, "groupCreated");
            }
            output.accept("PASS F4.1–F4.3 GRP-01 GRP-13 group and push on four sockets");
            step = "F4.4";
            var post = api.write(
                    "POST",
                    url + "/messages",
                    creator.token,
                    Map.of("text", "Kick-off at 10:00", "clientMessageId", UUID.randomUUID()),
                    201);
            for (var device : initial)
                check(
                        post.get("id")
                                .equals(device.next("message.created", deadline())
                                        .at("/message/id")),
                        "Group message");
            output.accept("PASS F4.4 CHT-05 group message on all devices");
            step = "F4.5–F4.7";
            api.call(url + "/members", member.token, Map.of("userIds", List.of(admin.profile.get("userId"))), 200);
            check(group.equals(a.next("conversation.joined", deadline()).get("conversationId")), "Joined group");
            system(a, "membersAdded");
            for (var device : initial) {
                system(device, "membersAdded");
                check(
                        device.next("conversation.updated", deadline())
                                        .path("memberCount")
                                        .asInt()
                                == 4,
                        "Member count");
            }
            check(post.equals(api.get(url + "/messages?afterSeq=0", admin.token).at("/items/1")), "Earlier history");
            api.get(url + "/members", member.token).get("items").forEach(this::identity);
            api.get(url + "/messages", member.token).get("people").forEach(this::identity);
            output.accept("PASS ORG-19 organization names only");
            output.accept("PASS F4.5–F4.7 GRP-05 GRP-06 GRP-13 joined and full history");
            step = "F5.1–F5.2";
            long end = deadline();
            api.write("DELETE", url + "/members/" + first.asString(), creator.token, Map.of(), 204);
            check(
                    "removed"
                            .equals(i.next("conversation.left", end)
                                    .path("reason")
                                    .asString("")),
                    "Group removal");
            for (var device : List.of(s, echo, m, a)) {
                system(device, "memberRemoved");
                device.next("conversation.updated", deadline());
            }
            api.call(url, owner.token, null, 404);
            output.accept("PASS F5.1–F5.2 GRP-07 GRP-08 conversation.left within 10 s");
            step = "F5.3";
            check(
                    "REMOVED_BY_CREATOR"
                            .equals(api.call(url + "/members", member.token, Map.of("userIds", List.of(first)), 403)
                                    .path("code")
                                    .asString("")),
                    "Add refused");
            output.accept("PASS F5.3 GRP-11 refused add");
            step = "F5.4–F5.5";
            api.write("POST", url + "/leave", creator.token, Map.of(), 204);
            for (var device : List.of(s, echo))
                check(
                        "left"
                                .equals(device.next("conversation.left", deadline())
                                        .path("reason")
                                        .asString("")),
                        "Creator left");
            for (var device : List.of(m, a)) handover(device, "memberLeft", member);
            i.quiet(System.nanoTime() + 500_000_000L);
            output.accept("PASS F5.4–F5.5 GRP-09 GRP-10 handover");
            step = "F7.1–F7.4";
            var solo = list + "/"
                    + api.call(
                                    list + "/groups",
                                    member.token,
                                    Map.of("name", "Design review", "memberIds", List.of(first)),
                                    201)
                            .path("id")
                            .asString();
            for (var device : List.of(m, i)) {
                device.next("conversation.created", deadline());
                system(device, "groupCreated");
            }
            api.write("POST", solo + "/leave", owner.token, Map.of(), 204);
            i.next("conversation.left", deadline());
            system(m, "memberLeft");
            m.next("conversation.updated", deadline());
            end = deadline();
            String reserved = api.get(base, member.token).get("username").asString();
            api.write("DELETE", base + "/members/" + second.asString(), admin.token, Map.of(), 204);
            check(
                    "USERNAME_TAKEN"
                            .equals(api.write(
                                            "PATCH",
                                            base + "/members/me",
                                            admin.token,
                                            Map.of("username", reserved),
                                            409)
                                    .path("code")
                                    .asString("")),
                    "Reserved username");
            output.accept("PASS ORG-17 reserved");
            m.next("membership.removed", end);
            check(
                    "NOT_A_MEMBER"
                            .equals(api.call(base, member.token, null, 403)
                                    .path("code")
                                    .asString("")),
                    "Organization access");
            check(
                    "MEMBER_REMOVED"
                            .equals(api.get(base + "/audit-log", owner.token)
                                    .at("/items/0/action")
                                    .asString("")),
                    "Removal audit");
            output.accept("PASS F7.1–F7.4 ORG-09 ID-11 removal and membership.removed");
            step = "F7.5";
            handover(a, "memberLeftOrganization", admin);
            check(api.get(url, admin.token).path("memberCount").asInt() == 1, "Remaining member");
            api.call(solo, owner.token, null, 404);
            m.quiet(System.nanoTime() + 1_000_000_000L);
            output.accept("PASS F7.5 GRP-14 GRP-10 GRP-24 cleanup, handover and closure");
            output.accept("SKIP F7.6 member search (milestone 17)");
        }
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
        identity(member);
        output.accept("PASS F3.1 member list");
        step = "F3.2";
        var list = base + "/conversations";
        var peer = Map.of("userId", member.get("userId"));
        var id = api.write("POST", list + "/direct", owner.token, peer, 201).get("id");
        check(
                id.equals(api.write("POST", list + "/direct", owner.token, peer, 200)
                        .get("id")),
                "DM identity");
        identity(api.get(list + "/" + id.asString(), owner.token).get("otherUser"));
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

    private void identity(JsonNode person) {
        check(
                person.has("username")
                        && person.has("nickname")
                        && !person.has("displayName")
                        && !person.has("fullName"),
                "Membership names");
    }
}
