package com.lalo.search.internal.index;

import java.util.Locale;

/** TRD 11.1. The alias serves searches. Writes name one index version. */
public enum IndexKind {
    MEMBERS,
    MESSAGES;

    /** The key in search.index_state and in the operations API. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String alias() {
        return "lalo-" + key();
    }

    public String index(int version) {
        return alias() + "-v" + version;
    }
}
