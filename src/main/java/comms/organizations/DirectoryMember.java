package comms.organizations;

import comms.organizations.events.MemberRole;
import comms.shared.UserId;
import java.time.Instant;

public record DirectoryMember(
        UserId userId,
        String username,
        @org.jspecify.annotations.Nullable String nickname,
        String email,
        MemberRole role,
        Instant joinedAt,
        String fullName) {
    public @org.jspecify.annotations.Nullable String displayName() {
        return nickname;
    }

    @Override
    public String toString() {
        return "DirectoryMember[userId=" + userId.value() + ", role=" + role + "]";
    }
}
