package comms.organizations.internal.membership;

import java.text.Normalizer;
import java.util.*;
import org.jspecify.annotations.Nullable;

/** ORG-17 and TRD 12.7. Requested names are folded only for ASCII A–Z. Generated names fold the account full name. */
public final class Usernames {
    private Usernames() {}

    // Keep the released schema until the contract change in PR 7.
    public static final String API_PATTERN = "[a-z0-9]+([._-][a-z0-9]+)*";
    public static final String PATTERN = "[a-z][a-z0-9]*([._-][a-z0-9]+)*";
    public static final int MIN = 3, MAX = 30, BASE = 26;
    private static final Set<String> RESERVED = Set.of(
            "admin",
            "support",
            "api",
            "login",
            "settings",
            "null",
            "undefined",
            "everyone",
            "channel",
            "group",
            "here",
            "all");

    public static String require(String input) {
        var name = normalize(input);
        if (name == null || name.length() < MIN || name.length() > MAX)
            throw invalid("SIZE", "Use 3 to 30 characters.");
        if (!name.matches(PATTERN)) throw invalid("PATTERN", "Start with a letter and use single separators.");
        if (RESERVED.contains(name)) throw invalid("RESERVED", "Choose another username.");
        return name;
    }

    private static comms.shared.ApiException invalid(String reason, String message) {
        return comms.shared.ApiException.validation(
                List.of(new comms.shared.FieldViolation("username", reason, message)));
    }

    /** Trims space separators and lower-cases only A–Z, so other characters still fail the pattern. */
    public static @Nullable String normalize(@Nullable String value) {
        return comms.organizations.internal.organization.Slug.normalize(value);
    }

    /** NFKD, drop marks, fold A–Z, join runs of [a-z0-9] with '.', cut to 26, drop a trailing separator.
     *  Empty when fewer than 3 characters remain (Q3 b) or the full name contains '@' (Q4). */
    static Optional<String> base(String fullName) {
        if (fullName.indexOf('@') >= 0) return Optional.empty(); // Q4
        var folded = Normalizer.normalize(fullName, Normalizer.Form.NFKD).replaceAll("\\p{M}+", "");
        var runs = new ArrayList<String>();
        var run = new StringBuilder();
        for (int i = 0; i < folded.length(); i++) {
            char c = folded.charAt(i);
            char lower = c >= 'A' && c <= 'Z' ? (char) (c + 32) : c;
            if ((lower >= 'a' && lower <= 'z') || (lower >= '0' && lower <= '9')) run.append(lower);
            else if (!run.isEmpty()) {
                runs.add(run.toString());
                run.setLength(0);
            }
        }
        if (!run.isEmpty()) runs.add(run.toString());
        var joined = cut(String.join(".", runs).replaceFirst("^[^a-z]+", ""), BASE);
        return joined.length() >= MIN && !RESERVED.contains(joined) ? Optional.of(joined) : Optional.empty();
    }

    /** Q3 a: cut so that base + "-" + n fits in 30 characters, then drop a trailing separator. */
    static String withSuffix(String base, int n) {
        String suffix = "-" + n;
        return cut(base, MAX - suffix.length()) + suffix;
    }

    private static String cut(String value, int limit) {
        return value.substring(0, Math.min(value.length(), limit)).replaceFirst("[.]$", "");
    }
}
