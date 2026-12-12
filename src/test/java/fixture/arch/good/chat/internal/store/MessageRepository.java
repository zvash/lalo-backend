package fixture.arch.good.chat.internal.store;

import com.lalo.shared.OrgId;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

abstract class MessageRepository {
    private JdbcClient jdbc;

    abstract MessageRow find(OrgId orgId, UUID id);

    abstract void insert(MessageRow row);

    private void privateHelper() {}

    static void staticHelper() {}

    record MessageRow(UUID id, OrgId orgId) {}
}
