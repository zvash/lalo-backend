package com.lalo.shared.internal.logging;

import java.util.regex.Pattern;

/** Last line of defense for recognizable secrets. Free text and request data must stay out at the source. */
final class SensitiveDataMasker {
    private static final Pattern SEARCH_URL = Pattern.compile("(/search/(?:members|messages)\\?)[^\\s\\\"]*");
    private static final Pattern SEARCH =
            Pattern.compile("(?i)(?:(?:%21|\\b)q|%71)(?:(?:\\[|%5b)(?:\\]|%5d))?=[^&\\s\\\"]*");
    private static final Pattern BEARER = Pattern.compile("(?i)\\bbearer\\s+[a-z0-9._~+/=-]+");
    private static final Pattern JWT = Pattern.compile("eyJ[\\w-]+\\.[\\w-]+\\.[\\w-]*");
    private static final Pattern SECRET_FIELD =
            Pattern.compile("(?i)\\b(ticket|token|password|secret|client_secret|access_token|refresh_token|code)="
                    + "(?:\"[^\"\\r\\n]*\"|'[^'\\r\\n]*'|[^&\\s\"']+)");
    private static final Pattern CREDENTIALS = Pattern.compile("://[^/\\s@?#]+@");
    private static final Pattern EMAIL = Pattern.compile("(?<![\\w.%+-])[\\w.%+-]++@[\\w.-]+\\.[a-zA-Z]{2,}");
    private static final Pattern TOKEN = Pattern.compile("(?<![\\w-])[\\w-]{43}(?![\\w-])");

    private SensitiveDataMasker() {}

    static String mask(String text) {
        text = SEARCH_URL.matcher(text).replaceAll("$1[masked]");
        text = SEARCH.matcher(text).replaceAll("q=[masked]");
        text = CREDENTIALS.matcher(text).replaceAll("://[credentials]@");
        text = BEARER.matcher(text).replaceAll("Bearer [token]");
        text = SECRET_FIELD.matcher(text).replaceAll("$1=[masked]");
        text = JWT.matcher(text).replaceAll("[jwt]");
        text = EMAIL.matcher(text).replaceAll("[email]");
        return TOKEN.matcher(text).replaceAll("[secret]");
    }
}
