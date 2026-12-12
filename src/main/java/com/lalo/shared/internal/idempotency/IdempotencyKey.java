package com.lalo.shared.internal.idempotency;

import static com.lalo.shared.Idempotent.HEADER;
import static java.nio.charset.StandardCharsets.UTF_8;

import com.lalo.shared.ApiException;
import com.lalo.shared.CommonErrorCode;
import com.lalo.shared.internal.web.ValidationErrors;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.util.StringUtils;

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
        if (!(request.getUserPrincipal() instanceof JwtAuthenticationToken auth) || !auth.isAuthenticated()) {
            throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
        }
        var jwt = auth.getToken();
        var issuer = jwt.getClaimAsString("iss");
        var subject = jwt.getSubject();
        if (!StringUtils.hasText(issuer) || !StringUtils.hasText(subject)) {
            throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
        }
        return storeKey(issuer, subject, key);
    }

    static String storeKey(String issuer, String subject, UUID key) {
        return "lalo:idem:" + digest(new byte[0], issuer, subject, key.toString());
    }

    static String fingerprint(HttpServletRequest request, byte[] body) {
        return digest(
                body, request.getMethod(), request.getRequestURI(), request.getQueryString(), request.getContentType());
    }

    // Prefix each variable-length field with its byte count. The remaining bytes are the body.
    private static String digest(byte[] body, @Nullable String... fields) {
        try {
            var hash = MessageDigest.getInstance("SHA-256");
            for (var field : fields) {
                var bytes = field == null ? null : field.getBytes(UTF_8);
                hash.update(ByteBuffer.allocate(Integer.BYTES)
                        .putInt(bytes == null ? -1 : bytes.length)
                        .array());
                if (bytes != null) {
                    hash.update(bytes);
                }
            }
            return HexFormat.of().formatHex(hash.digest(body));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
