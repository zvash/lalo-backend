package com.lalo.shared;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;
import org.springframework.boot.test.json.JacksonTester;

// Force non_null globally to verify that Jackson still writes nextCursor on the last page.
@JsonTest(properties = "spring.jackson.default-property-inclusion=non_null")
class CursorPageJsonTests {

    record Probe(@Nullable String value) {}

    @Autowired
    JacksonTester<CursorPage<String>> json;

    @Autowired
    JacksonTester<Probe> probe;

    @Test
    void nonNullInclusionIsActive() throws IOException {
        assertThat(probe.write(new Probe(null))).isStrictlyEqualToJson("{}");
    }

    @Test
    void includesNullNextCursorOnLastPage() throws IOException {
        assertThat(json.write(new CursorPage<>(List.of(), null)))
                .isStrictlyEqualToJson("{\"items\":[],\"nextCursor\":null}");
    }
}
