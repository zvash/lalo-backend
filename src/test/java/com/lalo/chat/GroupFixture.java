package com.lalo.chat;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static fixture.chat.ChatRequests.path;
import static org.assertj.core.api.Assertions.*;

import com.lalo.chat.events.*;
import com.lalo.shared.*;
import fixture.chat.ChatRequests;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;

abstract class GroupFixture extends SendFixture {
    ResponseEntity<String> post(ChatRequests user, String suffix, UUID retry, Object data) {
        return user.client
                .post()
                .uri(path(org) + suffix)
                .headers(h -> h.setBearerAuth(user.token))
                .header("Idempotency-Key", retry.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .body(data)
                .retrieve()
                .toEntity(String.class);
    }

    ResponseEntity<String> create(ChatRequests user, String name, List<?> ids, UUID retry) {
        return post(user, "groups", retry, Map.of("name", name, "memberIds", ids));
    }

    JsonNode created(ResponseEntity<String> reply) {
        assertThat(reply.getStatusCode().value()).as(reply.getBody()).isEqualTo(201);
        var view = JSON.readTree(reply.getBody());
        assertThat(reply.getHeaders().getLocation().toString())
                .isEqualTo(path(org) + view.get("id").asString());
        return view;
    }

    UUID createGroup(ChatRequests user, ChatRequests... others) {
        return UUID.fromString(created(create(
                        user,
                        "Group",
                        Arrays.stream(others).map(x -> x.user.value()).toList(),
                        UUID.randomUUID()))
                .get("id")
                .asString());
    }

    ChatRequests member() {
        var user = new ChatRequests(port);
        rows.put(org, user.user, MEMBER, ACTIVE);
        return user;
    }

    JsonNode detail(ChatRequests user, UUID id) {
        return body(user.get(path(org) + id), 200);
    }

    JsonNode history(ChatRequests user, UUID id) {
        return body(user.get(path(org) + id + "/messages?afterSeq=0"), 200).get("items");
    }

    ResponseEntity<String> add(ChatRequests user, UUID id, UUID retry, List<?> ids) {
        return post(user, id + "/members", retry, Map.of("userIds", ids));
    }

    JsonNode addPeople(ChatRequests user, UUID id, ChatRequests... others) {
        return body(
                add(
                        user,
                        id,
                        UUID.randomUUID(),
                        Arrays.stream(others).map(x -> x.user.value()).toList()),
                200);
    }

    ResponseEntity<String> remove(ChatRequests actor, UUID id, Object target) {
        return actor.client
                .delete()
                .uri(path(org) + id + "/members/" + target)
                .headers(h -> h.setBearerAuth(actor.token))
                .retrieve()
                .toEntity(String.class);
    }

    ResponseEntity<String> leave(ChatRequests actor, UUID id) {
        return actor.client
                .post()
                .uri(path(org) + id + "/leave")
                .headers(h -> h.setBearerAuth(actor.token))
                .retrieve()
                .toEntity(String.class);
    }

    void done(ResponseEntity<String> reply) {
        assertThat(reply.getStatusCode().value()).as(reply.getBody()).isEqualTo(204);
        assertThat(reply.getBody()).isNull();
    }

    ResponseEntity<String> rename(ChatRequests actor, UUID id, String name) {
        return actor.client
                .patch()
                .uri(path(org) + id)
                .headers(h -> h.setBearerAuth(actor.token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("name", name, "ignored", true))
                .retrieve()
                .toEntity(String.class);
    }
}
