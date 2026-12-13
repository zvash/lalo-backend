package com.lalo.organizations.internal.profile;

import java.util.IllformedLocaleException;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

public final class ProfileDefaults {
    static final String TIME_ZONE = "UTC";

    private ProfileDefaults() {}

    static String locale(@Nullable String tag) {
        var canonical = canonicalLocale(tag);
        return canonical == null ? "en" : canonical;
    }

    public static @Nullable String canonicalLocale(@Nullable String tag) {
        if (tag == null || tag.isBlank() || tag.length() > 35) {
            return null;
        }
        try {
            var canonical = new Locale.Builder().setLanguageTag(tag).build().toLanguageTag();
            return canonical.length() <= 35 ? canonical : null;
        } catch (IllformedLocaleException invalid) {
            return null;
        }
    }
}
