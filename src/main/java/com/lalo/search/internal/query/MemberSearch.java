package com.lalo.search.internal.query;

import com.lalo.identity.AccessPolicy;
import com.lalo.identity.Permission;
import com.lalo.organizations.MemberDirectory;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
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

    public MemberResults search(UserId caller, OrgId org, @Nullable String q, @Nullable String cursor, int limit) {
        var text = SearchText.member(q); // 400 on q
        var after = cursor == null ? null : cursors.member(cursor, org, text); // 400 on cursor
        // TRD 11.3: SEARCH_USE passed at order 100. Email follows the member list rule (TRD 12.3, MEMBER_DETAILS_READ).
        boolean email = access.allows(caller, org, Permission.MEMBER_DETAILS_READ);
        var page = queries.members(new MemberQuery(org, text, email, after, limit, caller));
        // Q9 A: the index can lag an exit by a few seconds. PostgreSQL decides who is active.
        var active = directory.activeMembers(
                org, page.hits().stream().map(MemberHit::userId).toList());
        var hits = page.hits().stream()
                .filter(hit -> active.contains(hit.userId()))
                .toList();
        // The next position comes from the last engine hit, even when the check removed it.
        var next = page.more() ? cursors.member(org, text, page.hits().getLast().key()) : null;
        return new MemberResults(hits, next);
    }
}
