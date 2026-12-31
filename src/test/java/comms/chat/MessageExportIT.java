package comms.chat;

import static org.assertj.core.api.Assertions.assertThat;

import comms.shared.*;
import fixture.chat.ChatRows;
import fixture.db.OwnerJdbc;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class MessageExportIT extends SendFixture {
    @Autowired
    MessageExport export;

    @Test
    @DisplayName("SRC-06: the export returns the stored state of USER messages of one organization")
    void find() {
        var id = post(dm);
        var conversation = new ConversationId(dm);
        var message = export.find(org, conversation, id).orElseThrow();
        assertThat(message.body()).isEqualTo("Private message");
        assertThat(message.senderId()).isEqualTo(a.user);
        assertThat(message.version()).isOne();
        assertThat(message.toString()).doesNotContain("Private message");
        assertThat(export.find(new WorkspaceId(UUID.randomUUID()), conversation, id))
                .isEmpty();
        assertThat(export.find(org, new ConversationId(UUID.randomUUID()), id)).isEmpty();

        assertThat(edit(id, "Changed").getStatusCode().value()).isEqualTo(200);
        assertThat(export.find(org, conversation, id).orElseThrow().body()).isEqualTo("Changed");
        assertThat(delete(id).getStatusCode().value()).isEqualTo(200);
        var deleted = export.find(org, conversation, id).orElseThrow();
        assertThat(deleted.deleted()).isTrue();
        assertThat(deleted.version()).isEqualTo(3);
        // A SYSTEM fixture cannot carry edit or deletion timestamps (V14).
        owner.sql(
                        "update chat.message set kind='SYSTEM', sender_id=null, client_msg_id=null, body=null, system_event='{}', edited_at=null, deleted_at=null where id=?")
                .param(id)
                .update();
        assertThat(export.find(org, conversation, id)).isEmpty();
        assertThat(export.stream(org, null, null)).isEmpty();
    }

    @Test
    @DisplayName("TRD 7.4: pages keep the creation order and miss nothing with equal times")
    void pages() {
        var chats = new ChatRows(db);
        var group = new ConversationId(group());
        chats.messages(org, group, a.user, 1_201); // one creation time for all
        var second = chats.group(org, a.user, false, false);
        chats.messages(org, second, a.user, 3);
        chats.systemMessage(org, second, 4, "{\"type\":\"groupCreated\"}");
        var exported = export.stream(org, null, null).toList();
        assertThat(exported).hasSize(1_204).extracting(ExportedMessage::id).doesNotHaveDuplicates();
        assertThat(exported)
                .isSortedAccordingTo(Comparator.comparing(ExportedMessage::createdAt)
                        .thenComparing(message -> message.id().toString()));
        assertThat(export.stream(org, null, null).limit(1)).hasSize(1);
    }

    @Test
    @DisplayName("TRD 11.4: day counts use UTC days, live messages and the version sum")
    void days() {
        var chats = new ChatRows(db);
        var group = new ConversationId(group());
        chats.messages(org, group, a.user, 4);
        var midnight = Instant.now().truncatedTo(ChronoUnit.DAYS);
        at(group, 1, midnight.minusSeconds(1));
        at(group, 2, midnight);
        at(group, 3, midnight);
        at(group, 4, midnight);
        owner.sql("update chat.message set version=5 where conversation_id=? and seq=3")
                .param(group.value())
                .update();
        owner.sql("update chat.message set version=2, body=null, deleted_at=now() where conversation_id=? and seq=4")
                .param(group.value())
                .update();
        var today = LocalDate.ofInstant(midnight, ZoneOffset.UTC);
        assertThat(export.countByDay(org, midnight.minus(1, ChronoUnit.DAYS), midnight.plusSeconds(1)))
                .isEqualTo(Map.of(
                        today.minusDays(1), new MessageExport.DayCount(1, 1), today, new MessageExport.DayCount(2, 6)));
        assertThat(export.stream(org, midnight, null)).hasSize(3);
        assertThat(export.stream(org, null, midnight)).hasSize(1);
    }

    private void at(ConversationId id, long seq, Instant time) {
        owner.sql("update chat.message set created_at=? where conversation_id=? and seq=?")
                .params(java.sql.Timestamp.from(time), id.value(), seq)
                .update();
    }

    @Test
    @DisplayName("TRD 7.4: a page of one organization reads its index range, not the partitions")
    void messageIndexServesAPage() {
        // A sort can be cheaper for a missing tenant. Exercise a range that spans several pages.
        new ChatRows(db).messages(org, new ConversationId(dm), a.user, 5000);
        owner.sql("analyze chat.message").update();
        new OwnerJdbc(db).rollback(owner -> {
            owner.sql("set local enable_seqscan = off").update();
            var plan = String.join(
                    "\n", owner.sql("""
                            explain (costs off) select id from chat.message
                             where workspace_id = ? and kind = 'USER'
                               and (created_at, id) > (now() - interval '1 day', '00000000-0000-4000-8000-000000000002')
                             order by created_at, id limit 500
                            """).param(org.value()).query(String.class).list());
            assertThat(plan)
                    .contains("Merge Append", "workspace_id_created_at_id_idx")
                    .doesNotContain("Seq Scan", "Sort  ");
        });
    }
}
