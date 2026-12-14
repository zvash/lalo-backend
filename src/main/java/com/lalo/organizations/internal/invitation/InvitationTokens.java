package com.lalo.organizations.internal.invitation;

import java.security.*;
import java.util.*;
import java.util.regex.Pattern;

/** TRD 12.7: 256 bits from SecureRandom. Only the SHA-256 hash of the raw bytes is stored. */
final class InvitationTokens {
    static final int BYTES = 32;
    private static final Pattern FORMAT = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private final SecureRandom random = new SecureRandom();

    private static byte[] sha256(byte[] input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(input);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    IssuedToken next() {
        var raw = new byte[BYTES];
        random.nextBytes(raw);
        return new IssuedToken(ENCODER.encodeToString(raw), sha256(raw));
    }

    /** Empty for any malformed or non-canonical value, so callers answer 404 without a validation error (Q8 a). */
    static Optional<byte[]> hashOf(String token) {
        if (!FORMAT.matcher(token).matches()) return Optional.empty();
        var raw = Base64.getUrlDecoder().decode(token);
        // 43 characters carry 258 bits. Reject the three other spellings of the same 32 bytes.
        return ENCODER.encodeToString(raw).equals(token) ? Optional.of(sha256(raw)) : Optional.empty();
    }
}

record IssuedToken(String value, byte[] hash) {
    @Override
    public String toString() {
        return "IssuedToken[<redacted>]";
    }
}
