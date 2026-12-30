package fixture.arch.good.chat.internal.web;

import comms.shared.CursorPage;
import comms.shared.Idempotent;
import comms.shared.NotIdempotent;
import comms.shared.ReplayAccess;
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
