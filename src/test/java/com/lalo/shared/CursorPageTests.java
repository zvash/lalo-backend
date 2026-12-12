package com.lalo.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class CursorPageTests {
    private final CursorCodec codec = mock(CursorCodec.class);

    @Test
    void diagnosticsOmitQueryValuesAndPageContents() {
        assertThat(new CursorQuery("private", 10)).hasToString("CursorQuery[limit=10]");
        assertThat(new CursorPage<>(List.of("private"), "cursor")).hasToString("CursorPage[size=1]");
    }

    @Test
    void encodesOnlyTheLastReturnedRowAndExcludesTheLookahead() {
        when(codec.encode(20)).thenReturn("next");
        var page = CursorPage.fromLookahead(List.of(1, 2, 3), 2, row -> row * 10, Object::toString, codec);
        assertThat(page).isEqualTo(new CursorPage<>(List.of("1", "2"), "next"));
        verify(codec).encode(20);
        verifyNoMoreInteractions(codec);
    }

    @Test
    void fullShortAndEmptyFinalPagesHaveNoCursor() {
        for (var rows : List.of(List.of(1, 2), List.of(1), List.<Integer>of())) {
            var page = CursorPage.fromLookahead(rows, 2, row -> row, row -> row, codec);
            assertThat(page).isEqualTo(new CursorPage<>(rows, null));
        }
        verifyNoInteractions(codec);
    }
}
