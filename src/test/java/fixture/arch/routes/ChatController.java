package fixture.arch.routes;

import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({"/v1", "/unversioned"})
abstract class ChatController {
    record Member(String name) {}

    record Message(List<Member> members) {}

    record Helper(String value) {}

    @PostMapping("/messages")
    abstract void send(@RequestBody Message message);
}

@RestController
abstract class PeopleController {
    record Member(String id) {}

    record Helper(String value) {}

    @GetMapping("/v1/people")
    abstract ResponseEntity<List<Member>> people();

    @GetMapping("/ops/v1/helper")
    abstract Helper helper();
}
