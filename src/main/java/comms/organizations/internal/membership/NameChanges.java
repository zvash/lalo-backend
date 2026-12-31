package comms.organizations.internal.membership;

import comms.organizations.MemberName;
import org.jspecify.annotations.Nullable;

/** Null keeps the current value. An empty nickname clears it. */
public record NameChanges(
        @Nullable String username,
        @Nullable String nickname,
        @Nullable String fullName) {
    public NameChanges(@Nullable String username, @Nullable String nickname) {
        this(username, nickname, null);
    }

    public NameChanges {
        if (fullName != null) {
            fullName = comms.shared.Text.singleLine(fullName);
            if (fullName.isBlank()
                    || fullName.codePointCount(0, fullName.length()) > 100
                    || !fullName.matches(comms.shared.Text.SINGLE_LINE_PATTERN))
                throw comms.shared.ApiException.validation(java.util.List.of(
                        new comms.shared.FieldViolation("fullName", "INVALID_FORMAT", "Enter a name on one line.")));
        }
    }

    MemberName applyTo(MemberName current) {
        return new MemberName(
                username == null ? current.username() : Usernames.require(username),
                nickname == null ? current.nickname() : nickname.isEmpty() ? null : nickname,
                fullName == null ? current.fullName() : fullName);
    }

    @Override
    public String toString() {
        return "NameChanges[redacted]";
    }
}
