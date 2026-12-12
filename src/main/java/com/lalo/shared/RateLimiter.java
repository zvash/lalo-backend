package com.lalo.shared;

import com.lalo.shared.internal.web.RequestKeys;
import java.security.Principal;

/** For variable costs, call once after validation instead of also using {@link RateLimited}. */
public interface RateLimiter {
    /**
     * Charge the full cost or throw {@code RATE_LIMITED} with a retry delay.
     * For {@code group-add}, count distinct requested IDs, including existing members (TRD §8.6).
     */
    void consume(String policy, String subject, long cost);

    /** Use the same verified caller as a user-scoped {@link RateLimited} handler. */
    static String userSubject(Principal caller) {
        var jwt = RequestKeys.verifiedJwt(caller);
        return RequestKeys.digest(new byte[0], jwt.getClaimAsString("iss"), jwt.getSubject());
    }
}
