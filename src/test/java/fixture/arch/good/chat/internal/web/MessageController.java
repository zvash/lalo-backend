package fixture.arch.good.chat.internal.web;

import com.lalo.shared.CursorPage;
import com.lalo.shared.Idempotent;
import com.lalo.shared.NotIdempotent;
import com.lalo.shared.ReplayAccess;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
abstract class MessageController {
    record MessageResponse(UUID id) {}

    @GetMapping("/message")
    abstract MessageResponse message();

    @GetMapping("/page")
    abstract ResponseEntity<CursorPage<MessageResponse>> page();

    @GetMapping("/list")
    abstract List<MessageResponse> list();

    @NotIdempotent(reason = "The database deduplicates acknowledgements.")
    @RequestMapping("/ack")
    abstract void acknowledge();

    interface Access extends ReplayAccess {}

    @Idempotent(replayAccess = Access.class)
    @PostMapping("/empty")
    abstract ResponseEntity<Void> empty();

    String helper() {
        return "helper";
    }
}
