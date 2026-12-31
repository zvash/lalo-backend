package comms.organizations;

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

@AccessWebTest
@org.springframework.context.annotation.Import(InvitationRows.class)
@org.junit.jupiter.api.DisplayName("ORG-17 invitation names")
class JoinUsernameIT extends JoinNameFixture {

    @Test
    void reserved() {
        var guest = new OrgRequests(port);
        display(guest, "ana@example.test");
        expect(join(guest), 200);
        String username = name(guest);
        assertThat(username).matches("member-[0-9]{6}");
        rows.jdbc()
                .sql("update org.workspace_member set display_name='Ana' where org_id=? and user_id=?")
                .params(r.org.value(), guest.user.value())
                .update();
        for (var status : List.of(LEFT, REMOVED)) {
            rows.put(r.org, guest.user, MEMBER, status);
            display(guest, "Other Name");
            expect(join(guest), 200);
            assertThat(name(guest)).isEqualTo(username);
            assertThat(rows.jdbc()
                            .sql("select display_name from org.workspace_member where org_id=? and user_id=?")
                            .params(r.org.value(), guest.user.value())
                            .query(String.class)
                            .single())
                    .isEqualTo("Ana");
        }
    }
}
