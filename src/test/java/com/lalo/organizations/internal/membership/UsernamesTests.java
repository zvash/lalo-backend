package com.lalo.organizations.internal.membership;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.*;

@DisplayName("ORG-17 username folding")
class UsernamesTests {
    @Test
    void folding() {
        assertThat(Usernames.normalize(" OLIVIA ")).isEqualTo("olivia");
        assertThat(Usernames.normalize(" İ ")).doesNotMatch(Usernames.PATTERN);
        assertThat(Usernames.base("Olivia Stone")).contains("olivia.stone");
        assertThat(Usernames.base("Ana María López-Pérez")).contains("ana.maria.lopez.perez");
        assertThat(Usernames.base("ＡＢＣ")).contains("abc");
        assertThat(Usernames.base("Łukasz")).contains("ukasz");
        assertThat(Usernames.base("A B")).contains("a.b");
        for (String s : new String[] {"احمد", "Jo", "😀😀", "", "ines@acme.test"})
            assertThat(Usernames.base(s)).isEmpty();
        String base = "a".repeat(27);
        assertThat(Usernames.base(base + " " + "b".repeat(12))).contains(base);
        for (int n : new int[] {2, 999, 1000})
            assertThat(Usernames.withSuffix(base + "b", n))
                    .matches(Usernames.PATTERN)
                    .endsWith("-" + n)
                    .hasSizeLessThanOrEqualTo(32);
    }
}
