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
class EnglishOnlyIT extends JoinNameFixture {
    @Test
    void english() {
        expect(r.patch("/v1/me", Map.of("locale", "fa-IR")), 200);
        assertThat(expect(r.get("/v1/me"), 200).get("locale").asString()).isEqualTo("fa-IR");
        var result = r.client
                .patch()
                .uri(r.workspacePath + "/members/me")
                .headers(h -> {
                    h.setBearerAuth(r.token);
                    h.set("Accept-Language", "fa-IR");
                })
                .body(Map.of("nickname", "x"))
                .retrieve()
                .toEntity(String.class);
        var problem = expect(result, 400);
        assertThat(problem.get("title").asString()).matches("[A-Za-z .,]+");
        assertThat(problem.toString()).contains("Use 2 to 100 characters.");
    }
}
