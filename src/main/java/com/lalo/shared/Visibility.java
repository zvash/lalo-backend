package com.lalo.shared;

import java.util.Optional;

/** Maps an access-scoped lookup to the same response for missing and hidden resources. */
public final class Visibility {
    private Visibility() {}

    /** The caller must already have scoped the lookup to the resources this user can see. */
    public static <T> T orNotFound(Optional<T> visible, ErrorCode notFound) {
        if (notFound.httpStatus() != 404) {
            throw new IllegalArgumentException(notFound.code() + " is not a 404 code");
        }
        return visible.orElseThrow(() -> new ApiException(notFound));
    }
}
