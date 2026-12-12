package fixture.arch.good.chat.internal.web;

import com.lalo.shared.CursorPage;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
abstract class MessageController {
    record MessageResponse(UUID id) {}

    @GetMapping("/message")
    abstract MessageResponse message();

    @GetMapping("/page")
    abstract ResponseEntity<CursorPage<MessageResponse>> page();

    @RequestMapping("/list")
    abstract List<MessageResponse> list();

    @RequestMapping("/ack")
    abstract void acknowledge();

    @RequestMapping("/empty")
    abstract ResponseEntity<Void> empty();

    String helper() {
        return "helper";
    }
}
