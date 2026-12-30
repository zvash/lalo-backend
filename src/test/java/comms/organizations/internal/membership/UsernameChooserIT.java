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
        var id = new OrgId(UUID.randomUUID());
        var user = new UserId(UUID.randomUUID());
        rows.profile(user);
        assertThat(chooser.choose(id, user, null)).isEqualTo("fixture");
        for (var status : List.of(ACTIVE, LEFT, REMOVED)) {
            var holder = new UserId(UUID.randomUUID());
            rows.put(id, holder, MEMBER, status);
            String name =
                    switch (status) {
                        case ACTIVE -> "fixture";
                        case LEFT -> "fixture-3";
                        default -> "fixture-2";
                    };
            rows.jdbc()
                    .sql("update org.membership set username=? where org_id=? and user_id=?")
                    .params(name, id.value(), holder.value())
                    .update();
            assertThat(chooser.choose(id, user, null)).isEqualTo(status == REMOVED ? "fixture-4" : "fixture-2");
        }
        assertThat(chooser.choose(new OrgId(UUID.randomUUID()), user, null)).isEqualTo("fixture");
        rows.jdbc()
                .sql("update org.user_profile set display_name='احمد' where user_id=?")
                .param(user.value())
                .update();
        var random = new Random(1);
        rows.jdbc()
                .sql("update org.membership set username=? where org_id=? and status='LEFT'")
                .params("member-%06d".formatted(random.nextInt(1000000)), id.value())
                .update();
        assertThat(chooser.choose(id, user, null)).isEqualTo("member-%06d".formatted(random.nextInt(1000000)));
    }
}
