package comms.organizations.internal.profile;

import java.util.UUID;

public record UserProfile(UUID userId, String email, String fullName, String timeZone, String locale) {
    @Override
    public String toString() {
        return "UserProfile[userId=" + userId + "]";
    }
}
