package com.lalo.shared;

import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.Nullable;

/** Recheck current access to the target or returned resource before any cached data is sent.
 * For creation, use the returned ID. Throw the normal API denial if access has changed.
 * The original write still needs its own checks inside the transaction.
 */
@FunctionalInterface
public interface ReplayAccess {
    void check(HttpServletRequest request, int status, @Nullable String location, byte[] body);
}
