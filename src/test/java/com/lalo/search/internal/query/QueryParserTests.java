package com.lalo.search.internal.query;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.lalo.shared.*;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("SRC-09 Parse unquoted filters")
class QueryParserTests {
    @Test
    void f6() {
        var query = QueryParser.parse("\"release plan\" FROM:@Ines after:2026-11-01");
        assertThat(query.text()).isEqualTo("\"release plan\"");
        assertThat(query.usernames()).containsExactly("ines");
        assertThat(query.notBefore()).isEqualTo(Instant.parse("2026-11-01T00:00:00Z"));
    }

    @Test
    void filterWords() {
        for (var literal :
                List.of("\"from:ines\"", "\"unclosed from:ines", "before:2026-13-01", "سلام 😀", "from:x", "from:bad-"))
            assertThat(QueryParser.parse(literal).text()).isEqualTo(literal);
        var filters = QueryParser.parse("from:ines FROM:@Other after:2026-03-02 after:2026-01-01");
        assertThat(filters.usernames()).containsExactlyInAnyOrder("ines", "other");
        assertThat(filters.text()).isNull();
        assertThat(filters.notBefore()).isEqualTo(Instant.parse("2026-03-02T00:00:00Z"));
    }
}
