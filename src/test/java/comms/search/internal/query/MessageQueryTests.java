package comms.search.internal.query;

import static org.assertj.core.api.Assertions.*;

import comms.shared.ConversationId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MessageQueryTests {
    final WorkspaceId org = new WorkspaceId(UUID.randomUUID());
    final ConversationId id = new ConversationId(UUID.randomUUID());
    final UserId user = new UserId(UUID.randomUUID());

    MessageQuery query(List<ConversationId> ids, int limit, MessageSortKey key) {
        return new MessageQuery(org, ids, "private", null, null, null, MessageSort.DATE, key, limit, user);
    }

    @Test
    void scopeAndPosition() {
        assertThatIllegalArgumentException().isThrownBy(() -> query(List.of(), 1, null));
        assertThatIllegalArgumentException().isThrownBy(() -> query(java.util.Collections.nCopies(10001, id), 1, null));
        for (int n : new int[] {0, 101})
            assertThatIllegalArgumentException().isThrownBy(() -> query(List.of(id), n, null));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> query(List.of(id), 1, new MessageSortKey(1d, 1, id.value(), 1)));
        assertThat(query(List.of(id), 100, null).toString()).doesNotContain("private");
    }
}
