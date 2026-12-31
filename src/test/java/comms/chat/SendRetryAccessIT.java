package comms.chat;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SendRetryAccessIT extends SendFixture {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void retryAfterParticipationEnds(boolean close) {
        var id = group();
        var original = body(send(id, key), 201);
        if (close) {
            owner.sql(
                            "update chat.conversation_member set status='ENDED',ended_at=now(),end_reason='LEFT',ended_by=user_id where conversation_id=?")
                    .param(id)
                    .update();
            owner.sql("update chat.conversation set status='CLOSED',closed_at=now(),member_count=0 where id=?")
                    .param(id)
                    .update();
        } else {
            owner.sql(
                            "update chat.conversation_member set status='ENDED',ended_at=now(),end_reason='REMOVED_BY_CREATOR',ended_by=? where conversation_id=? and user_id=?")
                    .params(b.user.value(), id, a.user.value())
                    .update();
            owner.sql("update chat.conversation set member_count=1 where id=?")
                    .param(id)
                    .update();
        }
        var before = snapshot(id);
        var retry = send(id, key);
        assertThat(problem(retry, 404, "CONVERSATION_NOT_FOUND"))
                .isEqualTo(problem(send(UUID.randomUUID(), key), 404, "CONVERSATION_NOT_FOUND"));
        assertThat(retry.getBody() + retry.getHeaders())
                .doesNotContain(original.get("id").asString());
        assertThat(snapshot(id)).isEqualTo(before);
    }

    @Test
    void retryAfterLeaving() {
        body(send(dm, key), 201);
        a.client
                .post()
                .uri("/v1/workspaces/" + org.value() + "/leave")
                .headers(h -> h.setBearerAuth(a.token))
                .retrieve()
                .toBodilessEntity();
        var before = snapshot(dm);
        problem(send(dm, key), 403, "NOT_A_MEMBER");
        assertThat(snapshot(dm)).isEqualTo(before);
    }
}
