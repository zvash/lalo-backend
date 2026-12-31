package comms.search.internal.query;

import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public record MemberQuery(
        WorkspaceId workspace,
        String text,
        boolean withEmail,
        @Nullable MemberSortKey after,
        int limit,
        UserId caller) {
    public MemberQuery {
        Objects.requireNonNull(workspace);
        Objects.requireNonNull(caller);
        Objects.requireNonNull(text);
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("Invalid limit");
    }

    @Override
    public String toString() {
        return "MemberQuery[redacted]";
    }
}
