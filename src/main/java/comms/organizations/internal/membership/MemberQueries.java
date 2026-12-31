package comms.organizations.internal.membership;

import comms.organizations.internal.store.MembershipRepository;
import comms.shared.CursorCodec;
import comms.shared.CursorPage;
import comms.shared.CursorQuery;
import comms.shared.UserId;
import java.util.List;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class MemberQueries {
    private final MembershipRepository memberships;
    private final CursorCodec codec;
    private final comms.organizations.internal.store.WorkspaceRepository workspaces;

    public List<MyWorkspace> workspaces(UserId user) {
        return workspaces.mine(user);
    }

    MemberQueries(
            MembershipRepository memberships,
            CursorCodec codec,
            comms.organizations.internal.store.WorkspaceRepository workspaces) {
        this.workspaces = workspaces;
        this.memberships = memberships;
        this.codec = codec;
    }

    public List<MyOrganization> all(UserId user) {
        return memberships.activeOrganizations(user, null, Integer.MAX_VALUE);
    }

    public <T> CursorPage<T> mine(UserId user, CursorQuery query, Function<MyOrganization, T> mapper) {
        var after = query.cursor() == null ? null : codec.decode(query.cursor(), MyOrganizationPosition.class);
        int limit = query.limitOrDefault();
        return CursorPage.fromLookahead(
                memberships.activeOrganizations(user, after, limit + 1),
                limit,
                row -> new MyOrganizationPosition(1, "joinedAtAsc", row.joinedAt(), row.id()),
                mapper,
                codec);
    }

    public <T> CursorPage<T> page(
            comms.shared.WorkspaceId workspace,
            @Nullable MemberStatus status,
            CursorQuery query,
            Function<MemberView, T> mapper) {
        var after = query.cursor() == null
                ? null
                : codec.decode(query.cursor(), MemberPosition.class).userId();
        int limit = query.limitOrDefault();
        return CursorPage.fromLookahead(
                memberships.page(workspace, status, after, limit + 1),
                limit,
                row -> new MemberPosition(1, "userIdAsc", row.userId()),
                mapper,
                codec);
    }
}
