package com.lalo.realtime.internal.ticket;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

public final class Tickets {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Pattern SHAPE = Pattern.compile("[A-Za-z0-9_-]{43}");

    private Tickets() {}

    public static String next() {
        var bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return ENCODER.encodeToString(bytes);
    }

    static boolean wellFormed(@Nullable String value) {
        return value != null
                && SHAPE.matcher(value).matches()
                && ENCODER.encodeToString(Base64.getUrlDecoder().decode(value)).equals(value);
    }

    static String key(String ticket) {
        try {
            var bytes = Base64.getUrlDecoder().decode(ticket);
            var digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            return "rt:ticket:{" + HexFormat.of().formatHex(digest) + "}";
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
