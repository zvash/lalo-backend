package com.lalo.organizations.internal.profile;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ProfileDefaultsTests {
    @Test
    void canonicalizesValidTags() {
        assertThat(ProfileDefaults.locale("fa-ir")).isEqualTo("fa-IR");
        assertThat(ProfileDefaults.locale("zh-hant-tw")).isEqualTo("zh-Hant-TW");
    }

    @Test
    void fallsBackToEnglish() {
        for (String tag : new String[] {
            null,
            "",
            "en_US",
            "fr-",
            "en-x-12345678-12345678-12345678-12345678",
            "iw-x-12345678-12345678-12345678-12345678"
        }) {
            assertThat(ProfileDefaults.locale(tag)).isEqualTo("en");
        }
    }
}
