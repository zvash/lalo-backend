package fixture.arch.bad.chat.internal.web;

import fixture.arch.bad.RootWiring;
import fixture.arch.bad.chat.internal.store.MessageRow;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
public abstract class MessageController {
    private JdbcClient jdbc;
    private RootWiring wiring;

    @RequestMapping("/row")
    abstract MessageRow row();

    @GetMapping("/wrapped-row")
    abstract ResponseEntity<MessageRow> wrappedRow();
}
