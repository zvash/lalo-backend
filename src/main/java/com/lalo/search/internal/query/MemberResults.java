package com.lalo.search.internal.query;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record MemberResults(List<MemberHit> items, @Nullable String nextCursor) {}
