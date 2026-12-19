package com.lalo.realtime;

import static fixture.organizations.OrgRequests.expect;
import static org.assertj.core.api.Assertions.assertThat;

import com.lalo.identity.spi.*;
import fixture.chat.ChatRequests;
import fixture.identity.AccessWebTest;
import fixture.organizations.MembershipRows;
import fixture.organizations.OrgRequests;
import fixture.realtime.RealtimeClient;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;

@AccessWebTest
class GroupRealtimeIT {
    @LocalServerPort
    int port;

    private String group;

    private RealtimeClient open(OrgRequests user) {
        var client = new RealtimeClient(port, RealtimeClient.ticket(port, user.token));
        client.ready();
        return client;
    }

    private JsonNode next(RealtimeClient client, String type) throws InterruptedException {
        var data = client.next(type).get("data");
        assertThat(data.get("conversationId").asString()).isEqualTo(group);
        return data;
    }

    private JsonNode system(RealtimeClient client, String type) throws InterruptedException {
        var message = next(client, "message.created").get("message");
        assertThat(message.at("/system/type").asString()).isEqualTo(type);
        return message;
    }

    private void left(long deadline, String reason, RealtimeClient... clients) throws InterruptedException {
        for (var client : clients) {
            var data = client.within("conversation.left", deadline).get("data");
            assertThat(data.get("reason").asString()).isEqualTo(reason);
            assertThat(data.get("conversationId").asString()).isEqualTo(group);
        }
    }

    private void leave(OrgRequests user, String path, RealtimeClient... clients) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        expect(user.send("POST", path + "/leave", null, null), 204);
        left(deadline, "left", clients);
    }

    @Test
    void groupLifecycleAcrossDevices(@Autowired MembershipRows rows) throws Exception {
        var sara = new OrgRequests(port);
        var mehmet = new OrgRequests(port);
        var ines = new OrgRequests(port);
        var ahmed = new OrgRequests(port);
        var fifth = new OrgRequests(port);
        var org = sara.org;
        for (var member : List.of(sara, mehmet, ines, ahmed, fifth))
            rows.put(org, member.user, OrganizationRole.MEMBER, MembershipStatus.ACTIVE);
        try (var s1 = open(sara);
                var s2 = open(sara);
                var m1 = open(mehmet);
                var m2 = open(mehmet);
                var i1 = open(ines);
                var i2 = open(ines);
                var a1 = open(ahmed);
                var a2 = open(ahmed);
                var last = open(fifth)) {
            var initial = List.of(s1, s2, m1, m2, i1, i2);
            var body = Map.of("name", "Team", "memberIds", List.of(mehmet.user.value(), ines.user.value()));
            var created = expect(sara.send("POST", ChatRequests.path(org) + "groups", body, UUID.randomUUID()), 201);
            group = created.get("id").asString();
            var path = ChatRequests.path(org) + group;
            for (var client : initial) {
                assertThat(next(client, "conversation.created").get("name").asString())
                        .isEqualTo("Team");
                system(client, "groupCreated");
            }

            // The first frame on either outsider socket must be its own join.
            var add = Map.of("userIds", List.of(ahmed.user.value()));
            var added = expect(mehmet.send("POST", path + "/members", add, UUID.randomUUID()), 200);
            for (var client : List.of(a1, a2)) {
                var joined = next(client, "conversation.joined");
                assertThat(joined.get("name").asString()).isEqualTo("Team");
                assertThat(joined.get("creatorId").asString())
                        .isEqualTo(sara.user.value().toString());
                assertThat(joined.get("memberCount").asInt()).isEqualTo(4);
                assertThat(joined.get("seq")).isEqualTo(added.get("seq"));
                assertThat(system(client, "membersAdded").get("seq")).isEqualTo(added.get("seq"));
            }
            for (var client : initial) {
                system(client, "membersAdded");
                count(client, 4);
            }

            // Start before the HTTP request so the deadline includes the commit.
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            expect(sara.send("DELETE", path + "/members/" + ines.user.value(), null, null), 204);
            left(deadline, "removed", i1, i2);
            var remaining = List.of(s1, s2, m1, m2, a1, a2);
            for (var client : remaining) {
                system(client, "memberRemoved");
                count(client, 3);
            }
            var post = Map.of("clientMessageId", UUID.randomUUID(), "text", "Hello");
            var sent = expect(sara.send("POST", path + "/messages", post, null), 201);
            for (var client : remaining)
                assertThat(next(client, "message.created").at("/message/id")).isEqualTo(sent.get("id"));
            expect(sara.patch(path + "/messages/" + sent.get("id").asString(), Map.of("text", "Edit")), 200);
            for (var client : remaining)
                assertThat(next(client, "message.updated").at("/message/text").asString())
                        .isEqualTo("Edit");
            expect(sara.patch(path, Map.of("name", "New")), 200);
            for (var client : remaining) {
                assertThat(system(client, "groupRenamed").at("/system/name").asString())
                        .isEqualTo("New");
                assertThat(next(client, "conversation.updated").get("name").asString())
                        .isEqualTo("New");
            }
            var another = Map.of("userIds", List.of(fifth.user.value()));
            expect(sara.send("POST", path + "/members", another, UUID.randomUUID()), 200);
            next(last, "conversation.joined");
            system(last, "membersAdded");
            for (var client : remaining) {
                system(client, "membersAdded");
                count(client, 4);
            }
            i1.quiet();
            i2.quiet();

            leave(mehmet, path, m1, m2);
            for (var client : List.of(s1, s2, a1, a2, last)) {
                system(client, "memberLeft");
                count(client, 3);
            }
            leave(sara, path, s1, s2);
            for (var client : List.of(a1, a2, last)) {
                system(client, "memberLeft");
                system(client, "creatorChanged");
                var updated = next(client, "conversation.updated");
                assertThat(updated.get("creatorId").asString())
                        .isEqualTo(ahmed.user.value().toString());
            }
            leave(ahmed, path, a1, a2);
            system(last, "memberLeft");
            system(last, "creatorChanged");
            count(last, 1);
            leave(fifth, path, last);
            last.quiet();
        }
    }

    private void count(RealtimeClient client, int expected) throws InterruptedException {
        var updated = next(client, "conversation.updated");
        assertThat(updated.get("memberCount").asInt()).isEqualTo(expected);
    }
}
