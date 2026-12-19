package com.lalo.organizations;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static fixture.organizations.OrgRequests.*;
import static org.assertj.core.api.Assertions.*;

import com.lalo.identity.*;
import com.lalo.identity.spi.*;
import com.lalo.shared.*;
import fixture.db.*;
import fixture.identity.*;
import fixture.organizations.*;
import java.util.*;
import org.junit.jupiter.api.Test;

@AccessWebTest
@org.springframework.context.annotation.Import(InvitationRows.class)
@org.junit.jupiter.api.DisplayName("ORG-17 ORG-18 own names")
class OwnNamesIT extends JoinNameFixture {
    @Test
    void update() {
        String path = r.path + "/members/me";
        String nick = "احمد\u200f\u2067سلام\u2069👩‍💻";
        var original = expect(r.patch(path, Map.of("username", " ANA ", "nickname", nick)), 200);
        assertThat(original.get("username").asString()).isEqualTo("ana");
        assertThat(original.get("nickname").asString()).isEqualTo(nick);
        for (var body : List.of(
                Map.of(),
                Map.of("unknown", "value"),
                Collections.singletonMap("nickname", null),
                Map.of("username", "ana")))
            assertThat(expect(r.patch(path, body), 200)).isEqualTo(original);
        for (String clear : List.of("", "   ")) {
            expect(r.patch(path, Map.of("nickname", "😀".repeat(100))), 200);
            assertThat(expect(r.patch(path, Map.of("nickname", clear)), 200)
                            .get("nickname")
                            .isNull())
                    .isTrue();
        }
        for (String bad : List.of("a", "😀".repeat(101)))
            assertThat(expect(r.patch(path, Map.of("nickname", bad)), 400).toString())
                    .contains("SIZE");
        assertThat(expect(r.patch(path, Map.of("username", "..")), 400).toString())
                .contains("SIZE", "PATTERN");
        var other = new OrgRequests(port);
        for (var status : List.of(ACTIVE, LEFT, REMOVED)) {
            rows.put(r.org, other.user, MEMBER, status);
            rows.jdbc()
                    .sql("update org.membership set username='ines' where org_id=? and user_id=?")
                    .params(r.org.value(), other.user.value())
                    .update();
            error(r.patch(path, Map.of("username", "INES", "nickname", "Changed")), 409, "USERNAME_TAKEN");
            if (status != ACTIVE) error(other.patch(path, Map.of()), 403, "NOT_A_MEMBER");
        }
        var audit = expect(r.get(r.path + "/audit-log"), 200).get("items");
        assertThat(audit).hasSize(1);
        assertThat(audit.get(0).toString()).contains("MEMBER_USERNAME_CHANGED").doesNotContain("ana", nick);
    }
}
