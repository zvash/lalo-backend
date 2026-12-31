package comms.organizations.internal.membership;

import static comms.identity.spi.MembershipStatus.*;
import static comms.identity.spi.OrganizationRole.*;
import static fixture.organizations.OrgRequests.*;
import static org.assertj.core.api.Assertions.*;

import comms.identity.*;
import comms.identity.spi.*;
import comms.shared.*;
import fixture.db.*;
import fixture.identity.*;
import fixture.organizations.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@AccessWebTest
@org.junit.jupiter.api.DisplayName("ORG-17 collisions")
class UsernameChooserIT {
    @Autowired
    MembershipRows rows;

    @Autowired
    comms.organizations.internal.store.MembershipRepository repo;

    @Autowired
    comms.organizations.internal.store.UserProfileRepository profiles;

    @Test
    void choose() {
        var chooser = new UsernameChooser(repo, profiles, new Random(1));
        var id = new WorkspaceId(UUID.randomUUID());
        var user = new UserId(UUID.randomUUID());
        rows.profile(user);
        assertThat(chooser.choose(id, user, null)).isEqualTo("fixture.user");
        UserId left = null;
        for (var status : List.of(ACTIVE, LEFT, REMOVED)) {
            var holder = new UserId(UUID.randomUUID());
            rows.put(id, holder, MEMBER, status);
            if (status == LEFT) left = holder;
            String name =
                    switch (status) {
                        case ACTIVE -> "fixture.user";
                        case LEFT -> "fixture.user-3";
                        default -> "fixture.user-2";
                    };
            rows.username(id, holder, name);
            assertThat(chooser.choose(id, user, null))
                    .isEqualTo(status == REMOVED ? "fixture.user-4" : "fixture.user-2");
        }
        assertThat(chooser.choose(new WorkspaceId(UUID.randomUUID()), user, null))
                .isEqualTo("fixture.user");
        rows.jdbc()
                .sql("update org.user_profile set full_name='احمد' where user_id=?")
                .param(user.value())
                .update();
        var random = new Random(1);
        rows.username(id, left, "member-%06d".formatted(random.nextInt(1000000)));
        assertThat(chooser.choose(id, user, null)).isEqualTo("member-%06d".formatted(random.nextInt(1000000)));
    }
}
