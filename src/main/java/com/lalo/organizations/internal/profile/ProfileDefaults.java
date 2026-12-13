package com.lalo.organizations.internal.profile;

import java.util.IllformedLocaleException;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

final class ProfileDefaults {
    static final String TIME_ZONE = "UTC";

    private ProfileDefaults() {}

    static String locale(@Nullable String tag) {
        if (tag == null || tag.isBlank() || tag.length() > 35) {
            return "en";
        }
        try {
            var canonical = new Locale.Builder().setLanguageTag(tag).build().toLanguageTag();
            return canonical.length() <= 35 ? canonical : "en";
        } catch (IllformedLocaleException invalid) {
            return "en";
        }
    }
}
