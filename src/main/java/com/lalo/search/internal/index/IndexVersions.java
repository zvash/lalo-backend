package com.lalo.search.internal.index;

import java.util.Set;

/** Create, publish and retire index versions (TRD 11.1, 11.4). Callers hold the search.index_state row lock. */
public interface IndexVersions {

    /** Create the version if it is missing and point the alias at it and at no other version. */
    void ensure(IndexKind kind, int version);

    /** Create an empty version. Removes an abandoned one with the same number first. */
    void create(IndexKind kind, int version);

    /** Make every acknowledged write visible. */
    void refresh(IndexKind kind, int version);

    /** Move the alias to this version in one atomic step. */
    void publish(IndexKind kind, int version);

    /** Remove every other version of this index. */
    void retireOthers(IndexKind kind, Set<Integer> keep);
}
