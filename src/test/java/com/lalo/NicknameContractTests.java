package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.util.HashSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class NicknameContractTests {
    private static final JsonNode SCHEMAS =
            new JsonMapper().readTree(new File("api/openapi.json")).at("/components/schemas");

    @Test
    @DisplayName("ORG-19 every nickname property states the visible nickname rule")
    void visibleNicknames() {
        var names = new HashSet<String>();
        for (String name : SCHEMAS.propertyNames()) {
            var nickname = SCHEMAS.path(name).at("/properties/nickname");
            if (nickname.isMissingNode()) continue;
            names.add(name);
            assertThat(nickname.path("description").asString(""))
                    .as(name)
                    .contains(
                            "fewer than 2 visible characters",
                            "@username",
                            "bidirectional isolate",
                            "White_Space",
                            "Default_Ignorable_Code_Point",
                            "Cc, Cf, Cs, M",
                            "U+2800",
                            "Apps refuse",
                            "before sending",
                            "server accepts");
        }
        assertThat(names)
                .contains(
                        "MemberResponse",
                        "MemberNamesResponse",
                        "OrganizationResponse",
                        "MyMembershipResponse",
                        "PersonResponse",
                        "GroupMemberResponse",
                        "UpdateOwnNamesRequest");
        assertThat(SCHEMAS.at("/MemberResponse/description").asString())
                .contains("@username", "fewer than 2 visible characters");
    }

    @Test
    @DisplayName("ORG-18 own names document nickname length and removal")
    void nicknameInput() {
        assertThat(SCHEMAS.at("/UpdateOwnNamesRequest/properties/nickname/description")
                        .asString())
                .contains("2 to 100 characters", "Empty removes it");
    }
}
