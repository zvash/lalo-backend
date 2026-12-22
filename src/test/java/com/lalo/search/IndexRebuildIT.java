package com.lalo.search;

import static com.lalo.identity.spi.MembershipStatus.ACTIVE;
import static com.lalo.identity.spi.OrganizationRole.OWNER;
import static org.assertj.core.api.Assertions.assertThat;

import com.lalo.search.internal.index.*;
import com.lalo.search.internal.rebuild.RebuildJob;
import com.lalo.shared.*;
import fixture.chat.ChatRows;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;

class IndexRebuildIT extends SearchFixture {
    @Autowired
    RebuildJob rebuild;

    @BeforeEach
    @AfterEach
    void finishOpenRebuilds() {
        rebuild.run();
    }

    @Test
    @DisplayName("TRD 11.4: searches never miss while a rebuild runs, and live changes reach both versions")
    void noDowntime() throws Exception {
        var known = send("Always found");
        awaitFound(known);
        awaitIndexed();
        var group = new ChatRows(db).group(org, a.user, false, false);
        new ChatRows(db).messages(org, group, a.user, 1_200); // three batches that no event announced
        int before = state(IndexKind.MESSAGES).currentVersion();

        var stop = new AtomicBoolean();
        var misses = new AtomicInteger();
        var searches = new AtomicInteger();
        try (var searcher = Executors.newSingleThreadExecutor()) {
            var searching = searcher.submit(() -> {
                while (!stop.get()) {
                    if (!engine.finds(MESSAGES, org, known)) misses.incrementAndGet();
                    searches.incrementAndGet();
                }
            });
            assertThat(lifecycle.start(IndexKind.MESSAGES).writeVersions()).containsExactly(before, before + 1);

            var added = send("Added during the rebuild");
            var edited = send("Old text");
            body(a.edit(org, dm, edited, Map.of("text", "New text")), 200);
            var deleted = send("Gone");
            body(a.deleteMessage(org, dm, deleted), 200);
            awaitIndexed();
            for (int version : List.of(before, before + 1)) {
                var index = IndexKind.MESSAGES.index(version);
                assertThat(engine.document(index, org, added.toString())
                                .get("found")
                                .asBoolean())
                        .isTrue();
                assertThat(engine.document(index, org, edited.toString())
                                .at("/_source/body")
                                .asString())
                        .isEqualTo("New text");
                assertThat(engine.document(index, org, deleted.toString())
                                .get("found")
                                .asBoolean())
                        .isFalse();
            }
            rebuild.run();
            stop.set(true);
            searching.get(10, TimeUnit.SECONDS);
        }

        assertThat(misses).hasValue(0);
        assertThat(searches).hasPositiveValue();
        var state = state(IndexKind.MESSAGES);
        assertThat(state.status()).isEqualTo(RebuildStatus.IDLE);
        assertThat(state.currentVersion()).isEqualTo(before + 1);
        assertThat(state.cursor()).isNull();
        assertThat(engine.call("GET", "/_alias/" + MESSAGES, null).propertyNames())
                .containsExactly(IndexKind.MESSAGES.index(before + 1));
        assertMessagesMatch(MESSAGES, org);

        // The old version stays for running searches. The nightly job removes it.
        engine.call("GET", "/" + IndexKind.MESSAGES.index(before), null);
        lifecycle.retire(IndexKind.MESSAGES);
        assertThat(engine.call("GET", "/" + IndexKind.MESSAGES.index(before), null, 404)
                        .get("status")
                        .asInt())
                .isEqualTo(404);
    }

    @Test
    void members() {
        int before = state(IndexKind.MEMBERS).currentVersion();
        lifecycle.start(IndexKind.MEMBERS);
        rebuild.run();
        assertThat(state(IndexKind.MEMBERS).currentVersion()).isEqualTo(before + 1);
        engine.refresh(MEMBERS);
        assertThat(engine.all(MEMBERS, org))
                .extracting(hit -> hit.at("/_source/user_id").asString())
                .containsExactlyInAnyOrder(
                        a.user.value().toString(), b.user.value().toString());
    }

    @Test
    @DisplayName("TRD 11.4: an interrupted rebuild continues after the last finished organization")
    void resumes() {
        var first = organizationWithMessages(new UUID(1, 1));
        var second = organizationWithMessages(new UUID(1, 2));
        var started = lifecycle.start(IndexKind.MESSAGES);
        // As if the first run stopped after the first organization.
        lifecycle.advance(started, first);
        rebuild.run();
        var index = index(IndexKind.MESSAGES);
        assertThat(state(IndexKind.MESSAGES).currentVersion()).isEqualTo(started.nextVersion());
        assertThat(indexedMessages(index, first)).isEmpty();
        assertMessagesMatch(index, second);
        lifecycle.start(IndexKind.MESSAGES);
        rebuild.run();
        assertMessagesMatch(index(IndexKind.MESSAGES), first);
    }

    private OrgId organizationWithMessages(UUID id) {
        var organization = new OrgId(id);
        rows.put(organization, a.user, OWNER, ACTIVE);
        var chats = new ChatRows(db);
        var group = chats.group(organization, a.user, false, false);
        chats.messages(organization, group, a.user, 3);
        chats.systemMessage(organization, group, 4, "{\"type\":\"groupCreated\"}"); // never exported
        return organization;
    }

    @Test
    @DisplayName("TRD 11.4: a failed rebuild keeps the published version and can start again")
    void failed() {
        int before = state(IndexKind.MESSAGES).currentVersion();
        var first = lifecycle.start(IndexKind.MESSAGES);
        lifecycle.fail(first);
        rebuild.run();
        assertThat(state(IndexKind.MESSAGES).currentVersion()).isEqualTo(before);
        assertThat(state(IndexKind.MESSAGES).status()).isEqualTo(RebuildStatus.FAILED);
        var next = lifecycle.start(IndexKind.MESSAGES);
        assertThat(next.nextVersion()).isEqualTo(before + 1);
        assertThat(next.updatedAt()).isAfter(first.updatedAt());
        var stale = Assertions.assertThatExceptionOfType(OptimisticLockingFailureException.class);
        stale.isThrownBy(() -> lifecycle.advance(first, org));
        stale.isThrownBy(() -> lifecycle.finish(first));
        stale.isThrownBy(() -> lifecycle.fail(first));
        assertThat(state(IndexKind.MESSAGES)).isEqualTo(next);
    }
}
