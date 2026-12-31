package comms.chat.internal.web;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import comms.chat.internal.group.GroupMembers;
import comms.shared.UserId;
import comms.shared.UserPrincipal;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.servlet.HandlerMapping;
import tools.jackson.databind.json.JsonMapper;

class GroupReplayAccessTests {
    @Test
    void metadata() {
        var groups = mock(GroupMembers.class);
        var json = new JsonMapper();
        var access = new GroupReplayAccess(groups, json);
        var org = UUID.randomUUID();
        var id = UUID.randomUUID();
        var location = "/v1/workspaces/" + org + "/conversations/" + id;
        var request = new MockHttpServletRequest();
        request.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, Map.of("workspaceId", org.toString()));
        var principal = mock(UserPrincipal.class);
        when(principal.userId()).thenReturn(new UserId(UUID.randomUUID()));
        request.setUserPrincipal(principal);
        var data = json.writeValueAsBytes(Map.of("kind", "GROUP", "id", id));
        for (var url : Arrays.asList(
                null,
                location.replace(org.toString(), UUID.randomUUID().toString()),
                location + "x",
                location.replace(id.toString(), UUID.randomUUID().toString())))
            assertThatIllegalStateException().isThrownBy(() -> access.check(request, 201, url, data));
        assertThatIllegalStateException().isThrownBy(() -> access.check(request, 200, location, data));
        assertThatIllegalStateException()
                .isThrownBy(() -> access.check(
                        request, 201, location, json.writeValueAsBytes(Map.of("kind", "DIRECT", "id", id))));
        assertThatIllegalStateException()
                .isThrownBy(() -> access.check(
                        request,
                        400,
                        null,
                        json.writeValueAsBytes(Map.of("status", 400, "code", "VALIDATION_FAILED", "id", id))));
        access.check(request, 400, null, json.writeValueAsBytes(Map.of("status", 400, "code", "VALIDATION_FAILED")));
        request.setAttribute(
                HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE,
                Map.of("workspaceId", org.toString(), "id", id.toString()));
        assertThatIllegalStateException().isThrownBy(() -> access.check(request, 200, location, data));
        assertThatIllegalStateException().isThrownBy(() -> access.check(request, 201, null, data));
        verifyNoInteractions(groups);
    }
}
