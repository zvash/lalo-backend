package fixture.arch.bad.chat.internal.web;

import com.lalo.shared.CursorPage;
import com.lalo.shared.UserId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

interface ObjectEndpoint {
    @GetMapping("/object")
    Object object();
}

@RestController
abstract class BaseController {}

abstract class InvalidResponsesController extends BaseController implements ObjectEndpoint {
    record MessageResponse(UUID id) {}

    record MemberResponse(List<UserId> ids) {}

    @Override
    public abstract Object object();

    @GetMapping("/optional")
    abstract ResponseEntity<Optional<MessageResponse>> optional();

    @GetMapping("/map")
    abstract Map<UUID, MessageResponse> map();

    @GetMapping("/wildcard")
    abstract ResponseEntity<CursorPage<? extends MessageResponse>> wildcard();

    @GetMapping("/raw")
    @SuppressWarnings("rawtypes")
    abstract List raw();

    @GetMapping("/string")
    abstract String string();
}
