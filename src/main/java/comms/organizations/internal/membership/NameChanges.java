package comms.organizations.internal.membership;

import comms.organizations.MemberName;
import org.jspecify.annotations.Nullable;

/** Null keeps the current value. An empty nickname clears it. */
public record NameChanges(
        @Nullable String username, @Nullable String nickname) {
    MemberName applyTo(MemberName current) {
        return new MemberName(
                username == null ? current.username() : Usernames.require(username),
                nickname == null ? current.nickname() : nickname.isEmpty() ? null : nickname,
                current.fullName());
    }

    @Override
    public String toString() {
        return "NameChanges[redacted]";
    }
}
