package com.lalo.identity;

import com.lalo.shared.UserId;
import java.util.Collection;
import java.util.Set;

/** Current account state for callers without a user token. Each call reads the identity links. */
public interface AccountStatus {
    int MAX_IDS = 1_000;

    /** Returns false for disabled and unknown accounts. */
    boolean isActive(UserId userId);

    /** Returns only active users. Throws IllegalArgumentException above MAX_IDS distinct users. */
    Set<UserId> active(Collection<UserId> userIds);
}
