package comms.search.internal.query;

import comms.identity.AccessPolicy;
import comms.identity.WorkspacePermission;
import comms.organizations.MemberDirectory;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class MemberSearch {
    private final SearchQueries queries;
    private final AccessPolicy access;
    private final MemberDirectory directory;
    private final SearchCursors cursors;

    MemberSearch(SearchQueries queries, AccessPolicy access, MemberDirectory directory, SearchCursors cursors) {
        this.queries = queries;
        this.access = access;
        this.directory = directory;
        this.cursors = cursors;
    }

    public MemberResults search(
            UserId caller, WorkspaceId workspace, @Nullable String q, @Nullable String cursor, int limit) {
        var text = SearchText.member(q); // 400 on q
        var after = cursor == null ? null : cursors.member(cursor, workspace, text); // 400 on cursor
        // TRD 11.3: SEARCH_USE passed at order 100. Email follows the member list rule (TRD 12.3, MEMBER_DETAILS_READ).
        boolean email = access.allows(caller, workspace, WorkspacePermission.MEMBER_DETAILS_READ);
        var page = queries.members(new MemberQuery(workspace, text, email, after, limit, caller));
        // Q9 A: the index can lag an exit by a few seconds. PostgreSQL decides who is active.
        var active = directory.activeMembers(
                workspace, page.hits().stream().map(MemberHit::userId).toList());
        var hits = page.hits().stream()
                .filter(hit -> active.contains(hit.userId()))
                .toList();
        // The next position comes from the last engine hit, even when the check removed it.
        var next = page.more()
                ? cursors.member(workspace, text, page.hits().getLast().key())
                : null;
        return new MemberResults(hits, next);
    }
}
