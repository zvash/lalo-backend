package com.lalo.search.internal.query;

import java.util.List;

/** Up to limit hits. more = the engine had another hit after them (TRD 9.1 lookahead). */
public record HitPage<T>(List<T> hits, boolean more) {}
