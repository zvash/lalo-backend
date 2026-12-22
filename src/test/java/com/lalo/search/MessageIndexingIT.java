package com.lalo.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.lalo.chat.MessageExport;
import com.lalo.chat.events.MessagePosted;
import com.lalo.search.internal.index.*;
import com.lalo.search.internal.rebuild.OrganizationReindexer;
import com.lalo.shared.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

class MessageIndexingIT extends SearchFixture {
    @Autowired
    SearchIndex index;

    @Autowired
    MessageExport export;

    @Autowired
    OrganizationReindexer reindexer;

    @Test
    @DisplayName("SRC-06: a sent, edited or deleted message changes the search results within 5 seconds")
    void visibleWithinFiveSeconds() {
        var id = send("Quarterly budget");
        awaitFound(id);
        assertThat(engine.document(MESSAGES, org, id.toString()).get("_source").propertyNames())
                .containsExactlyInAnyOrder(
                        "org_id", "conversation_id", "sender_id", "body", "seq", "version", "created_at");

        body(a.edit(org, dm, id, Map.of("text", "Yearly forecast")), 200);
        await().atMost(VISIBLE).until(() -> found("forecast").contains(id.toString()));
        assertThat(found("budget")).doesNotContain(id.toString());

        body(a.deleteMessage(org, dm, id), 200);
        await().atMost(VISIBLE).until(() -> !engine.finds(MESSAGES, org, id));
        assertThat(meters.get("lalo.search.index.lag")
                        .tag("index", "messages")
                        .timer()
                        .count())
                .isPositive();
    }

    private List<String> found(String word) {
        return engine.search(MESSAGES, org, "{\"match\":{\"body\":\"" + word + "\"}}").stream()
                .map(hit -> hit.get("_id").asString())
                .toList();
    }

    @Test
    @DisplayName("SRC-06: a late event never brings back deleted text, also after OpenSearch forgot the delete")
    void lateEvents() {
        var id = send("Deleted secret");
        awaitFound(id);
        var delayed = export.find(org, new ConversationId(dm), id).orElseThrow();
        var posted = new MessagePosted(
                id,
                new ConversationId(dm),
                org,
                1,
                1,
                a.user,
                List.of(a.user, b.user),
                "Deleted secret",
                Instant.now());
        body(a.deleteMessage(org, dm, id), 200);
        awaitIndexed();

        probe.publish(posted);
        awaitIndexed();
        assertThat(engine.document(MESSAGES, org, id.toString()).get("found").asBoolean())
                .isFalse();

        var versions = List.of(state(IndexKind.MESSAGES).currentVersion());
        var control = UUID.randomUUID();
        write(versions, control, 2, null);
        engine.forgetDeletes(index(IndexKind.MESSAGES), "0s");
        try {
            engine.refresh(MESSAGES);
            // Same routing and shard. Prove a stale write really can pass after marker expiry.
            await().atMost(VISIBLE).until(() -> {
                write(versions, control, 1, "control");
                return engine.document(MESSAGES, org, control.toString())
                        .get("found")
                        .asBoolean();
            });
            write(versions, control, 2, null);
            probe.publish(posted);
            awaitIndexed();
            assertThat(engine.document(MESSAGES, org, id.toString())
                            .get("found")
                            .asBoolean())
                    .isFalse();
            // A rebuild could have read the live row before deletion and stalled past expiry.
            reindexer.writeMessages(org, versions, List.of(delayed));
            assertThat(engine.document(MESSAGES, org, id.toString())
                            .get("found")
                            .asBoolean())
                    .isFalse();
        } finally {
            engine.forgetDeletes(index(IndexKind.MESSAGES), "60s");
        }
    }

    @Test
    @DisplayName("TRD 11.4: the higher version wins in every order")
    void versions() {
        var versions = List.of(state(IndexKind.MESSAGES).currentVersion());
        var id = UUID.randomUUID();
        write(versions, id, 2, "second");
        write(versions, id, 1, "first");
        write(versions, id, 2, "repeated");
        assertThat(source(id).get("body").asString()).isEqualTo("second");
        write(versions, id, 3, null);
        write(versions, id, 2, "second");
        assertThat(engine.document(MESSAGES, org, id.toString()).get("found").asBoolean())
                .isFalse();
        write(versions, id, 4, "fourth");
        assertThat(source(id).get("version").asInt()).isEqualTo(4);
    }

    private tools.jackson.databind.JsonNode source(UUID id) {
        return engine.document(MESSAGES, org, id.toString()).get("_source");
    }

    private void write(List<Integer> versions, UUID id, int version, String text) {
        var document = text == null
                ? null
                : new MessageDocument(org.value(), dm, a.user.value(), text, 1, version, Instant.now(), null);
        index.write(IndexKind.MESSAGES, versions, List.of(new IndexWrite(org, id.toString(), version, document)));
    }

    @Test
    @DisplayName("SRC-06: system messages are never indexed")
    void noSystemMessages() {
        var group = body(
                a.client
                        .post()
                        .uri(fixture.chat.ChatRequests.path(org) + "groups")
                        .headers(headers -> headers.setBearerAuth(a.token))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("name", "Release team", "memberIds", List.of(b.user.value())))
                        .retrieve()
                        .toEntity(String.class),
                201);
        var id = UUID.fromString(group.get("id").asString());
        var text = Map.of("clientMessageId", UUID.randomUUID(), "text", "Kick-off");
        var sent = UUID.fromString(body(a.send(org, id, text), 201).get("id").asString());
        awaitFound(sent);
        awaitIndexed();
        assertThat(indexedMessages(MESSAGES, org).keySet()).containsExactly(sent.toString());
    }
}
