package comms.shared.internal.web;

public final class TestCursors {
    public static comms.shared.CursorCodec codec() {
        return new JsonCursorCodec();
    }
}
