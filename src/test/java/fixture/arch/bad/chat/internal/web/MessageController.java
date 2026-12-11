package fixture.arch.bad.chat.internal.web;

import fixture.arch.bad.RootWiring;
import org.springframework.jdbc.core.simple.JdbcClient;

public class MessageController {
    private JdbcClient jdbc;
    private RootWiring wiring;
}
