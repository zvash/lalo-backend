package com.lalo.shared.internal.idempotency;

import static com.lalo.shared.Idempotent.HEADER;
import static com.lalo.shared.internal.web.RequestKeys.digest;

import com.lalo.shared.internal.web.RequestKeys;
import com.lalo.shared.internal.web.ValidationErrors;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;

final class IdempotencyKey {
    private IdempotencyKey() {}

    static String from(HttpServletRequest request) {
        var headers = request.getHeaders(HEADER);
        if (!headers.hasMoreElements()) {
            throw ValidationErrors.missing(HEADER);
        }
        var value = headers.nextElement();
        UUID key;
        try {
            key = UUID.fromString(value);
        } catch (IllegalArgumentException invalid) {
            throw ValidationErrors.invalid(HEADER);
        }
        // UUID.fromString also accepts abbreviated groups.
        if (headers.hasMoreElements() || !key.toString().equalsIgnoreCase(value)) {
            throw ValidationErrors.invalid(HEADER);
        }
        var jwt = RequestKeys.verifiedJwt(request.getUserPrincipal());
        return storeKey(jwt.getClaimAsString("iss"), jwt.getSubject(), key);
    }

    static String storeKey(String issuer, String subject, UUID key) {
        return "lalo:idem:" + digest(new byte[0], issuer, subject, key.toString());
    }

    static String fingerprint(HttpServletRequest request, byte[] body) {
        return digest(
                body, request.getMethod(), request.getRequestURI(), request.getQueryString(), request.getContentType());
    }
}
