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
        Instant joinedAt) {
    @Override
    public String toString() {
        return "DirectoryMember[userId=" + userId.value() + ", role=" + role + "]";
    }
}
