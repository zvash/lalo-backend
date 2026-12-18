package com.lalo.chat.internal.web;

import com.lalo.chat.events.*;
import com.lalo.chat.internal.ChatErrorCode;
import com.lalo.chat.internal.group.*;
import com.lalo.identity.*;
import com.lalo.shared.*;
import io.swagger.v3.oas.annotations.*;
import io.swagger.v3.oas.annotations.media.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.*;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.HandlerMapping;
import tools.jackson.databind.json.JsonMapper;

@Component
record GroupReplayAccess(GroupMembers groups, JsonMapper json) implements ReplayAccess {
    public void check(HttpServletRequest request, int status, @Nullable String location, byte[] body) {
        var path = (Map<?, ?>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        var org = new OrgId(UUID.fromString((String) path.get("orgId")));
        var caller = ((UserPrincipal) request.getUserPrincipal()).userId();
        ConversationId target;
        try {
            var data = json.readTree(body);
            if (status == 400
                    && location == null
                    && "VALIDATION_FAILED".equals(data.path("code").asString(""))
                    && data.path("status").asInt(0) == 400
                    && Set.of("status", "code", "type", "traceId", "instance", "title", "detail", "errors")
                            .containsAll(data.propertyNames())) return;
            if (path.get("id") instanceof String id) {
                if (status != 200
                        || location != null
                        || !data.path("added").isArray()
                        || !data.path("alreadyMembers").isArray()
                        || !data.path("memberCount").isIntegralNumber()
                        || !data.has("seq")) throw new IllegalStateException();
                target = ConversationIds.parse(id);
            } else {
                if (status != 201 || !"GROUP".equals(data.required("kind").stringValue()))
                    throw new IllegalStateException();
                var value = data.required("id").stringValue();
                target = ConversationIds.parse(value);
                if (!("/v1/orgs/" + org.value() + "/conversations/" + target.value()).equals(location))
                    throw new IllegalStateException();
            }
        } catch (RuntimeException invalid) {
            throw new IllegalStateException("Invalid group replay metadata");
        }
        if (!groups.isActiveParticipant(org, caller, target))
            throw new ApiException(ChatErrorCode.CONVERSATION_NOT_FOUND);
    }
}
