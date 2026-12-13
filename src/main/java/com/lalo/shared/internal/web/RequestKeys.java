package com.lalo.shared.internal.web;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.lalo.shared.ApiException;
import com.lalo.shared.CommonErrorCode;
import com.lalo.shared.UserId;
import com.lalo.shared.UserPrincipal;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.Principal;
import java.util.HexFormat;
import org.jspecify.annotations.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.util.StringUtils;

/** Shared caller checks and unambiguous digests for Valkey keys. */
public final class RequestKeys {
    private RequestKeys() {}

    public static @Nullable UserId authenticatedUserId(@Nullable Principal caller) {
        if (caller instanceof UserPrincipal user && caller instanceof Authentication auth && auth.isAuthenticated()) {
            return user.userId();
        }
        return null;
    }

    public static Jwt verifiedJwt(@Nullable Principal caller) {
        if (!(caller instanceof JwtAuthenticationToken auth) || !auth.isAuthenticated()) {
            throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
        }
        var jwt = auth.getToken();
        var issuer = jwt.getClaimAsString("iss");
        var subject = jwt.getSubject();
        if (!StringUtils.hasText(issuer) || !StringUtils.hasText(subject)) {
            throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
        }
        return jwt;
    }

    // Prefix each variable-length field with its byte count. The remaining bytes are the body.
    public static String digest(byte[] body, @Nullable String... fields) {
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
