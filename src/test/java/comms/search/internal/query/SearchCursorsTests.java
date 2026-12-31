package comms.search.internal.query;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import comms.shared.*;
import comms.shared.WorkspaceId;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SearchCursorsTests {
    final SearchCursors cursors = new SearchCursors(comms.shared.internal.web.TestCursors.codec());
    final WorkspaceId org = new WorkspaceId(UUID.randomUUID());
    final UUID id = UUID.randomUUID();

    @Test
    void binding() {
        var key = new MemberSortKey(1.25, id);
        var token = cursors.member(org, "x", key);
        assertThat(cursors.member(token, org, "x")).isEqualTo(key);
        assertThatThrownBy(() -> cursors.member(token, org, "y")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> cursors.member(token, new WorkspaceId(id), "x"))
                .isInstanceOf(ApiException.class);
        var digest = SearchCursors.digest("x");
        for (var sort : MessageSort.values()) {
            var k = new MessageSortKey(
                    sort == MessageSort.DATE ? null : Double.MAX_VALUE, Long.MAX_VALUE, id, Long.MAX_VALUE);
            var cursor = cursors.message(org, sort, digest, k);
            assertThat(cursor.length()).isLessThan(512);
            assertThat(cursors.message(cursor, org, sort, digest)).isEqualTo(k);
            assertThatThrownBy(() -> cursors.message(cursor, org, sort, SearchCursors.digest("y")))
                    .isInstanceOf(ApiException.class);
            assertThatThrownBy(() -> cursors.message(
                            cursor, org, sort == MessageSort.DATE ? MessageSort.RELEVANCE : MessageSort.DATE, digest))
                    .isInstanceOf(ApiException.class);
            assertThatThrownBy(() -> cursors.member(cursor, org, "x")).isInstanceOf(ApiException.class);
            assertThatThrownBy(() -> cursors.message(token, org, sort, digest)).isInstanceOf(ApiException.class);
        }
    }
}
