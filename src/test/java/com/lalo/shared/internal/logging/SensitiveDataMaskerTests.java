package com.lalo.shared.internal.logging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class SensitiveDataMaskerTests {
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "Authorization: bEaReR abc._~+/-== | Authorization: Bearer [token]",
                "failed eyJabc.eyJdef.ghi-jkl | failed [jwt]",
                "eyJabc.def. | [jwt]",
                "user+alias@example.test | [email]",
                "rediss://user:pass@redis.example.test:6379/0 | rediss://[credentials]@redis.example.test:6379/0",
                "redis://:private@localhost | redis://[credentials]@localhost",
                "password=\"private phrase\" | password=[masked]",
                "?ticket=xyz&token=abc | ?ticket=[masked]&token=[masked]",
                "PASSWORD=abc secret=def | PASSWORD=[masked] secret=[masked]",
                "client_secret=xyz&code=123 | client_secret=[masked]&code=[masked]",
                "access_token=abc&refresh_token=xyz | access_token=[masked]&refresh_token=[masked]"
            })
    void masksRecognizableSecrets(String input, String expected) {
        assertThat(SensitiveDataMasker.mask(input)).isEqualTo(expected);
    }

    @Test
    void matchesWholeBase64UrlTokensIncludingHyphensAtEitherEnd() {
        var chars = "A".repeat(42);
        for (String token : new String[] {chars + "-", "-" + chars, chars + "_", chars + "a"}) {
            assertThat(SensitiveDataMasker.mask("/" + token + "?")).isEqualTo("/[secret]?");
            assertThat(SensitiveDataMasker.mask("_" + token)).isEqualTo("_" + token);
            assertThat(SensitiveDataMasker.mask(token + "-")).isEqualTo(token + "-");
        }
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "019414a0-2a7f-7c11-b7e8-0a6febdacefd",
                "4bf92f3577b34da6a3ce929d0e0e4736",
                "com.lalo.shared.internal.web.ProblemDetailsAdvice",
                "/v1/orgs/{orgId}",
                "/v1/invitations/{token}"
            })
    void keepsDiagnosticValues(String value) {
        assertThat(SensitiveDataMasker.mask(value)).isEqualTo(value);
    }
}
