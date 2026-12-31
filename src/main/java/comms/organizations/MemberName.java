package comms.organizations;

import org.jspecify.annotations.Nullable;

public record MemberName(String username, @Nullable String nickname, String fullName) {
    public @Nullable String displayName() {
        return nickname;
    }

    @Override
    public String toString() {
        return "MemberName[redacted]";
    }
}
