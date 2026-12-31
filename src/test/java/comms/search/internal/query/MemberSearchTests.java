package comms.search.internal.query;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import comms.identity.AccessPolicy;
import comms.identity.WorkspacePermission;
import comms.organizations.MemberDirectory;
import comms.shared.*;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MemberSearchTests {
    @Test
    void checksCurrentAccess() {
        var org = new WorkspaceId(UUID.randomUUID());
        var user = new UserId(UUID.randomUUID());
        var access = mock(AccessPolicy.class);
        var directory = mock(MemberDirectory.class);
        var queries = mock(SearchQueries.class);
        var cursors = new SearchCursors(comms.shared.internal.web.TestCursors.codec());
        var search = new MemberSearch(queries, access, directory, cursors);
        var key = new MemberSortKey(1, user.value());
        for (boolean show : List.of(false, true)) {
            when(access.allows(user, org, WorkspacePermission.MEMBER_DETAILS_READ))
                    .thenReturn(show);
            when(queries.members(new MemberQuery(org, "x", show, null, 1, user)))
                    .thenReturn(new HitPage<>(List.of(new MemberHit(user, "abc", null, null, Map.of(), key)), true));
            var result = search.search(user, org, "x", null, 1);
            assertThat(result.items()).isEmpty();
            assertThat(result.nextCursor()).isEqualTo(cursors.member(org, "x", key));
        }
    }
}
