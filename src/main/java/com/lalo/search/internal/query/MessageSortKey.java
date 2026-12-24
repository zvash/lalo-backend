package com.lalo.search.internal.query;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record MessageSortKey(@Nullable Double score, long createdAt, UUID conversationId, long seq) {}
