package com.lalo.search;

import static org.assertj.core.api.Assertions.*;

import com.lalo.search.internal.index.*;
import com.lalo.search.internal.query.HitPage;
import com.lalo.search.internal.query.MemberField;
import com.lalo.search.internal.query.MemberQuery;
import com.lalo.search.internal.query.MessageHit;
import com.lalo.search.internal.query.MessageQuery;
import com.lalo.search.internal.query.MessageSort;
import com.lalo.search.internal.query.MessageSortKey;
import com.lalo.search.internal.query.SearchQueries;
import com.lalo.search.internal.query.TextPart;
import com.lalo.search.internal.rebuild.IndexLifecycle;
import com.lalo.shared.ConversationId;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import fixture.search.SearchIndexTest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@SearchIndexTest
class SearchQueriesIT {
    final OrgId org = new OrgId(UUID.randomUUID());
    final ConversationId id = new ConversationId(UUID.randomUUID());
    final UserId user = new UserId(UUID.randomUUID());

    @Autowired
    SearchQueries queries;

    @Autowired
    SearchIndex index;

    @Autowired
    IndexLifecycle lifecycle;

    @Autowired
    IndexVersions versions;

    final Instant now = Instant.ofEpochMilli(1750000000000L);
    final OrgId foreign = new OrgId(UUID.randomUUID());

    void put(IndexKind kind, List<IndexWrite> rows) {
        lifecycle.ensure(kind);
        var state = lifecycle.all().stream()
                .filter(s -> s.kind() == kind)
                .findFirst()
                .orElseThrow();
        index.write(kind, state.writeVersions(), rows);
        versions.refresh(kind, state.currentVersion());
    }

    IndexWrite message(OrgId tenant, ConversationId conversation, long seq) {
        return new IndexWrite(
                tenant,
                UUID.randomUUID().toString(),
                1,
                new MessageDocument(
                        tenant.value(),
                        conversation.value(),
                        user.value(),
                        "plans for كتاب " + "abc ".repeat(80),
                        seq,
                        1,
                        now,
                        null));
    }

    HitPage<MessageHit> page(String text, MessageSort sort, MessageSortKey key, List<ConversationId> scope) {
        return queries.messages(new MessageQuery(org, scope, text, user, now, now.plusSeconds(1), sort, key, 7, user));
    }

    @Test
    @DisplayName("SRC-07 SRC-10 Scope, tied scores and multilingual fragments")
    void messages() {
        var rows = new ArrayList<IndexWrite>();
        for (int i = 1; i <= 25; i++) rows.add(message(org, id, i));
        rows.add(message(foreign, id, 26));
        rows.add(message(org, new ConversationId(UUID.randomUUID()), 27));
        put(IndexKind.MESSAGES, rows);
        for (var sort : MessageSort.values()) {
            MessageSortKey key = null;
            long seq = 25;
            while (true) {
                var page = page("plan", sort, key, List.of(id));
                for (var hit : page.hits()) {
                    assertThat(hit.seq()).isEqualTo(seq--);
                    assertThat(hit.snippet()).anyMatch(TextPart::match);
                    assertThat(hit.snippet().stream()
                                    .mapToInt(t -> t.text().length())
                                    .sum())
                            .isLessThanOrEqualTo(160);
                }
                if (!page.more()) break;
                key = page.hits().getLast().key();
            }
            assertThat(seq).isZero();
        }
        var ids = new ArrayList<ConversationId>();
        ids.add(id);
        while (ids.size() < 10000) ids.add(new ConversationId(UUID.randomUUID()));
        assertThat(page("کتاب", MessageSort.DATE, null, ids).hits()).hasSize(7);
        assertThat(page(null, MessageSort.DATE, null, List.of(id))
                        .hits()
                        .getFirst()
                        .snippet())
                .isNotEmpty()
                .noneMatch(TextPart::match);
        assertThat(queries.messages(new MessageQuery(
                                org, List.of(id), null, null, null, now, MessageSort.DATE, null, 2, user))
                        .hits())
                .isEmpty();
        assertThat(queries.messages(new MessageQuery(
                                org,
                                List.of(id),
                                null,
                                new UserId(UUID.randomUUID()),
                                null,
                                null,
                                MessageSort.DATE,
                                null,
                                2,
                                user))
                        .hits())
                .isEmpty();
    }

    IndexWrite member(OrgId tenant, UserId uid, String name) {
        return new IndexWrite(
                tenant,
                UUID.randomUUID().toString(),
                1,
                new MemberDocument(
                        tenant.value(), uid.value(), "MEMBER", name, "Mohammad René", "prefix@example.test", now));
    }

    @Test
    @DisplayName("SRC-01 SRC-08 ORG-19 Member matching and disclosure")
    void members() {
        put(
                IndexKind.MEMBERS,
                List.of(
                        member(org, user, "alpha.delta"),
                        member(foreign, new UserId(UUID.randomUUID()), "alpha.delta")));
        assertThat(queries.memberByUsername(org, "ALPHA.DELTA")).contains(user);
        for (String term : List.of("alpha.delta", "alp", "del", "Moh Ren", "Mohamad", "prefix")) {
            var hits = queries.members(new MemberQuery(org, term, false, null, 5, user))
                    .hits();
            assertThat(hits).hasSize(1);
            var hit = hits.getFirst();
            assertThat(hit.userId()).isEqualTo(user);
            assertThat(hit.email()).isNull();
            assertThat(hit.highlights()).doesNotContainKey(MemberField.EMAIL);
        }
        var owner = queries.members(new MemberQuery(org, "prefix", true, null, 1, user))
                .hits()
                .getFirst();
        assertThat(owner.email()).isNotNull();
        assertThat(owner.highlights().get(MemberField.EMAIL)).anyMatch(TextPart::match);
    }
}
