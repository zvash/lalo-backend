package comms.search;

import static comms.identity.spi.MembershipStatus.*;
import static comms.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.*;

import comms.shared.UserId;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MessageSearchCapIT extends SearchFixture {
    @Test
    @DisplayName("SRC-07 TR-10 Even explicit filters respect the newest 10,000")
    void cap() {
        owner.sql("""
with created as (
insert into chat.conversation(id,workspace_id,kind,created_by,member_count,user_low,user_high,last_message_at)
select uuidv7(),:org,'DIRECT',:user,2,least(:user,peer),greatest(:user,peer),now()-n*interval '1 second'
from (select n,uuidv7() peer from generate_series(1,10001) n) pairs
returning id,workspace_id,user_low,user_high)
insert into chat.conversation_member(conversation_id,workspace_id,user_id)
select id,workspace_id,unnest(array[user_low,user_high]) from created
""").param("org", org.value()).param("user", a.user.value()).update();
        var ids = owner.sql(
                        "select id from chat.conversation where workspace_id=? and last_message_at is not null order by last_message_at desc")
                .param(org.value())
                .query(UUID.class)
                .list();
        assertThat(ids).hasSize(10001);
        var newest = ids.getFirst();
        var oldest = ids.getLast();
        for (var id : List.of(newest, oldest)) {
            var peer = owner.sql(
                            "select user_id from chat.conversation_member where workspace_id=? and conversation_id=? and user_id<>?")
                    .params(org.value(), id, a.user.value())
                    .query(UUID.class)
                    .single();
            rows.put(org, new UserId(peer), MEMBER, ACTIVE);
            assertThat(a.send(org, id, Map.of("text", "capmarker", "clientMessageId", UUID.randomUUID()))
                            .getStatusCode()
                            .value())
                    .isEqualTo(201);
        }
        owner.sql("update chat.conversation set last_message_at=now()-interval '2 days' where workspace_id=? and id=?")
                .params(org.value(), oldest)
                .update();
        awaitIndexed();
        engine.refresh(MESSAGES);
        var path = "/v1/workspaces/" + org.value() + "/search/messages?q=capmarker";
        var start = System.nanoTime();
        var result = a.get(path);
        System.out.println("TR-10 search milliseconds "
                + Duration.ofNanos(System.nanoTime() - start).toMillis());
        assertThat(result.getStatusCode().value()).isEqualTo(200);
        var page = JSON.readTree(result.getBody());
        assertThat(page.path("items").size()).isOne();
        assertThat(page.at("/items/0/conversationId").asString()).isEqualTo(newest.toString());
        assertThat(JSON.readTree(a.get(path + "&conversationId=" + oldest).getBody())
                        .path("items")
                        .size())
                .isZero();
        assertThat(meters.get("comms.search.access.conversations").summary().max())
                .isEqualTo(10000);
    }
}
