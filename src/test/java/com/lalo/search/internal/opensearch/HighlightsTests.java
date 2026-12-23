package com.lalo.search.internal.opensearch;

import static org.assertj.core.api.Assertions.*;

import com.lalo.search.internal.query.TextPart;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class HighlightsTests {
    @Test
    void runs() {
        var start = OpenSearchQueries.START;
        var end = OpenSearchQueries.END;
        assertThat(Highlights.parts("\u2060\u0002\u2060x\u0003\u2060")).containsExactly(new TextPart("\u2060x", true));
        var hit = start + "😀" + end + start + "اب" + end;
        assertThat(Highlights.parts(hit)).containsExactly(new TextPart("😀اب", true));
        assertThat(Highlights.parts("abc")).containsExactly(new TextPart("abc", false));
        assertThat(Highlights.best(Map.of("a", List.of("abc"), "b", List.of(hit)), "a", "b"))
                .isEqualTo(hit);
    }
}
