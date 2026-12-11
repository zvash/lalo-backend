package fixture.arch.good;

import fixture.arch.good.chat.ChatApi;
import javax.sql.DataSource;

record RootWiring(ChatApi chat, DataSource dataSource) {}
