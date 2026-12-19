package com.lalo.organizations.internal.membership;

import static com.lalo.organizations.internal.OrganizationsErrorCode.USERNAME_TAKEN;

import com.lalo.organizations.internal.store.*;
import com.lalo.shared.*;
import java.util.random.RandomGenerator;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class UsernameChooser {
    private final MembershipRepository memberships;
    private final UserProfileRepository profiles;
    private final RandomGenerator random;

    private static final int DRAWS = 100;

    @org.springframework.beans.factory.annotation.Autowired
    UsernameChooser(MembershipRepository memberships, UserProfileRepository profiles) {
        this(memberships, profiles, new java.security.SecureRandom());
    }

    UsernameChooser(MembershipRepository memberships, UserProfileRepository profiles, RandomGenerator random) {
        this.memberships = memberships;
        this.profiles = profiles;
        this.random = random;
    } // tests

    /** Call only while the organization row is locked (join) or was inserted in this transaction (create). */
    public String choose(OrgId org, UserId user, @Nullable String requested) {
        if (requested != null) {
            if (memberships.usernameTaken(org, requested, user)) throw new ApiException(USERNAME_TAKEN);
            return requested;
        }
        var base = Usernames.base(profiles.require(user).displayName());
        if (base.isPresent()) {
            var taken = memberships.usernamesLike(org, base.get()); // base and base-<digits>, every status
            if (!taken.contains(base.get())) return base.get();
            for (int n = 2; ; n++) {
                var name = Usernames.withSuffix(base.get(), n);
                if (!taken.contains(name)) return name;
            }
        }
        for (int i = 0; i < DRAWS; i++) { // member- and six digits, draw again on a conflict
            var name = String.format(java.util.Locale.ROOT, "member-%06d", random.nextInt(1_000_000));
            if (!memberships.usernameTaken(org, name, user)) return name;
        }
        throw new IllegalStateException("No free username");
    }
}
