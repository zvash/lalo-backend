package com.lalo.shared.internal.web;

public final class TestCursors {
    public static com.lalo.shared.CursorCodec codec() {
        return new JsonCursorCodec();
    }
}
