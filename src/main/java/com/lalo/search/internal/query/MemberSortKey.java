package com.lalo.search.internal.query;

import java.util.UUID;

public record MemberSortKey(double score, UUID userId) {}
