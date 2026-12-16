package fixture.realtime;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;

public final class ValkeyProbe {
    private ValkeyProbe() {}

    public static String ticketKey(String ticket) {
        try {
            var bytes = Base64.getUrlDecoder().decode(ticket);
            var digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            return "rt:ticket:{" + HexFormat.of().formatHex(digest) + "}";
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
