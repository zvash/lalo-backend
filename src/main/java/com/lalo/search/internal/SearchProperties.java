package com.lalo.search.internal;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** TRD 11 and 14.7. Defaults are in application.yaml. Errors name the setting only, never its value. */
@ConfigurationProperties("lalo.search")
public record SearchProperties(
        List<URI> uris,
        @Nullable String username,
        @Nullable String password,
        @Nullable String sslBundle,
        Duration connectTimeout,
        Duration responseTimeout,
        Duration queryTimeout,
        Duration adminTimeout,
        Duration backoff,
        int batchSize,
        Reconciliation reconciliation) {
    private static final Set<String> LOOPBACK = Set.of("localhost", "127.0.0.1", "[::1]");

    /** Compare whole UTC days up to {@code settle} ago, {@code days} back. */
    public record Reconciliation(int days, Duration settle) {
        public Reconciliation {
            if (days < 1 || settle.isNegative())
                throw new IllegalArgumentException("Invalid lalo.search.reconciliation settings");
        }
    }

    public SearchProperties {
        uris = List.copyOf(uris);
        if (uris.isEmpty() || !uris.stream().allMatch(SearchProperties::valid))
            throw new IllegalArgumentException("Invalid lalo.search.uris");
        if ((username == null) != (password == null))
            throw new IllegalArgumentException("Set both lalo.search.username and lalo.search.password or neither");
        if (!connectTimeout.isPositive()
                || !responseTimeout.isPositive()
                || !queryTimeout.isPositive()
                || !adminTimeout.isPositive()) throw new IllegalArgumentException("Invalid lalo.search timeouts");
        if (backoff.isNegative() || batchSize < 1 || batchSize > 1_000)
            throw new IllegalArgumentException("Invalid lalo.search.backoff or lalo.search.batch-size");
    }

    /** HTTPS outside this computer (TRD 11.5). Credentials belong in their own settings. */
    private static boolean valid(URI uri) {
        return uri.getHost() != null
                && uri.getUserInfo() == null
                && uri.getQuery() == null
                && uri.getFragment() == null
                && (uri.getPath() == null
                        || uri.getPath().isEmpty()
                        || uri.getPath().equals("/"))
                && ("https".equals(uri.getScheme())
                        || "http".equals(uri.getScheme()) && LOOPBACK.contains(uri.getHost()));
    }

    @Override
    public String toString() {
        return "SearchProperties[uris=" + uris.size() + "]";
    }
}
