package fixture.arch.good.chat.internal.store;

import org.springframework.jdbc.core.simple.JdbcClient;

record MessageRepository(JdbcClient jdbc) {}
