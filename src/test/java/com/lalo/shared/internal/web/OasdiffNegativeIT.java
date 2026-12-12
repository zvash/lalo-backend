package com.lalo.shared.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

class OasdiffNegativeIT {
    @Test
    void acceptsAnUnchangedEndpoint() throws IOException {
        var base = fixture("base.json");
        Oasdiff.assertCompatible(base, base);
    }

    @Test
    void rejectsRemovalForTheExpectedReason() throws IOException {
        var base = fixture("base.json");
        var revision = fixture("removed-endpoint.json");
        assertThatThrownBy(() -> Oasdiff.assertCompatible(base, revision))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("api-path-removed-without-deprecation")
                .hasMessageContaining("GET /v1/things");
    }

    @Test
    void reportsWarningsWithoutFailing() throws IOException {
        var report = Oasdiff.assertCompatible(fixture("with-parameter.json"), fixture("base.json"));
        assertThat(report).contains("warning", "request-parameter-removed");
    }

    @Test
    void failsIfTheToolCannotParseTheRevision() throws IOException {
        var base = fixture("base.json");
        assertThatThrownBy(() -> Oasdiff.assertCompatible(base, "{"))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("failed to load revision spec");
    }

    private static String fixture(String name) throws IOException {
        return new ClassPathResource("openapi/fixtures/" + name).getContentAsString(StandardCharsets.UTF_8);
    }
}
