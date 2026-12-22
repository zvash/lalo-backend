package com.lalo.search;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.MEMBER;
import static org.assertj.core.api.Assertions.assertThat;

import com.lalo.organizations.events.*;
import com.lalo.search.internal.index.*;
import com.lalo.search.internal.rebuild.*;
import fixture.chat.ChatRows;
import fixture.search.SearchEngine;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;

class SearchReconciliationIT extends SearchFixture {
    @Autowired
    RebuildJob rebuild;

    @Autowired
    ReconciliationJob reconciliation;

    @BeforeEach
    void cleanStart() {
        rebuild.run();
        reconciliation.run();
    }

    private double repaired(String index) {
        var counter = meters.find("lalo.search.reconciled").tag("index", index).counter();
        return counter == null ? 0 : counter.count();
    }

    /** Creation times {@code hours} ago, one hour apart. */
    private List<UUID> messages(int count, int hours) {
        var chats = new ChatRows(db);
        var group = chats.group(org, a.user, false, false);
        chats.messages(org, group, a.user, count);
        owner.sql("""
                update chat.message set created_at = now() - (? + seq) * interval '1 hour' where conversation_id = ?
                """).params(hours, group.value()).update();
        return owner.sql("select id from chat.message where conversation_id=? order by seq")
                .param(group.value())
                .query(UUID.class)
                .list();
    }

    @Test
    @DisplayName("TRD 11.4: the nightly job repairs missing, stale and leftover documents")
    void messagesRepaired() {
        var ids = messages(4, 24);
        reconciliation.run();
        var index = index(IndexKind.MESSAGES);
        assertMessagesMatch(index, org);

        // A nightly repair normally runs after the engine has forgotten the manual delete.
        double before;
        engine.forgetDeletes(index, "0s");
        try {
            engine.drop(index, org, ids.get(0).toString());
            owner.sql("update chat.message set body='Missed edit', version=2, edited_at=now() where id=?")
                    .param(ids.get(1))
                    .update();
            owner.sql("update chat.message set body=null, version=2, deleted_at=now() where id=?")
                    .param(ids.get(2))
                    .update();
            engine.refresh(index);
            before = repaired("messages");
            reconciliation.run();

        } finally {
            engine.forgetDeletes(index, "60s");
        }
        assertMessagesMatch(index, org);
        assertThat(engine.document(index, org, ids.get(1).toString())
                        .at("/_source/body")
                        .asString())
                .isEqualTo("Missed edit");
        assertThat(repaired("messages")).isGreaterThan(before);
        before = repaired("messages");
        reconciliation.run();
        assertThat(repaired("messages")).isEqualTo(before);
    }

    @Test
    @DisplayName("TRD 11.4: older messages need a full rebuild")
    void onlyTheLastSevenDays() {
        var old = messages(1, 24 * 9).getFirst();
        reconciliation.run();
        assertThat(indexedMessages(index(IndexKind.MESSAGES), org)).doesNotContainKey(old.toString());
        lifecycle.start(IndexKind.MESSAGES);
        rebuild.run();
        assertThat(indexedMessages(index(IndexKind.MESSAGES), org)).containsKey(old.toString());
    }

    @Test
    void membersRepaired() {
        var index = index(IndexKind.MEMBERS);
        for (var user : List.of(a.user, b.user)) probe.publish(new MemberJoined(org, user, MemberRole.MEMBER));
        awaitIndexed();
        engine.drop(index, org, SearchEngine.member(org, a.user));
        rows.put(org, b.user, MEMBER, LEFT); // no event
        reconciliation.run();
        engine.refresh(index);
        assertThat(engine.all(index, org))
                .extracting(hit -> hit.at("/_source/user_id").asString())
                .containsExactly(a.user.value().toString());

        owner.sql("update org.membership set username='missed-name' where org_id=? and user_id=?")
                .params(org.value(), a.user.value())
                .update();
        reconciliation.run();
        assertThat(engine.document(index, org, SearchEngine.member(org, a.user))
                        .at("/_source/username")
                        .asString())
                .isEqualTo("missed-name");
    }
}
